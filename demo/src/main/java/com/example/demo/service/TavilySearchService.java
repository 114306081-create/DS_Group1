package com.example.demo.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class TavilySearchService {

    // 一筆搜尋結果：標題、網址、Tavily 回傳的內容摘要
    public static class Hit {
        public final String title;
        public final String url;
        public final String snippet;

        public Hit(String title, String url, String snippet) {
            this.title = title;
            this.url = url;
            this.snippet = snippet == null ? "" : snippet;
        }
    }

    @Value("${tavily.enabled:false}")
    private boolean enabled;

    @Value("${tavily.apiKey:}")
    private String apiKey;

    private final RestTemplate restTemplate = new RestTemplate();

    // 舊版介面（標題 -> 網址），保留相容
    public Map<String, String> search(String query) {
        Map<String, String> results = new LinkedHashMap<>();
        for (Hit hit : searchWithSnippets(query)) {
            results.put(hit.title, hit.url);
        }
        return results;
    }

    // 新版介面：同時回傳內容摘要，讓無法爬取的網站也能評分
    public List<Hit> searchWithSnippets(String query) {
        return doSearch(query, null);
    }

    // 只在指定網域（例如官方售票平台）內搜尋。一般搜尋常撈不到官售頁，所以另外補搜一次
    public List<Hit> searchInDomains(String query, List<String> includeDomains) {
        return doSearch(query, includeDomains);
    }

    @SuppressWarnings("unchecked")
    private List<Hit> doSearch(String query, List<String> includeDomains) {
        List<Hit> hits = new ArrayList<>();

        if (!enabled) {
            return hits;
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", query);
        body.put("max_results", includeDomains == null ? 20 : 10);
        // 排除不相關的網站（旅遊訂房、社群、影音等）。tixcraft.com 已移出清單：
        // 官方售票網站即使無法爬取，也會改用 Tavily 摘要評分並保留
        if (includeDomains != null) {
            body.put("include_domains", includeDomains);
        } else {
            body.put("exclude_domains", List.of("pinterest.com", "trip.com", "booking.com", "tripadvisor.com", "youtube.com", "facebook.com", "instagram.com", "baidu.com", "gvm.com.tw", "viagogo.com", "vscinemas.com"));
        }

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

        ResponseEntity<Map<String, Object>> resp =
                restTemplate.postForEntity("https://api.tavily.com/search", request, (Class<Map<String, Object>>) (Class<?>) Map.class);
        Map<String, Object> respBody = resp.getBody();
        if (respBody == null) {
            return hits;
        }

        Object itemsObj = respBody.get("results");
        if (itemsObj instanceof List) {
            List<?> items = (List<?>) itemsObj;
            for (Object itemObj : items) {
                if (itemObj instanceof Map) {
                    Map<String, Object> item = (Map<String, Object>) itemObj;
                    Object titleObj = item.get("title");
                    Object urlObj = item.get("url");
                    Object contentObj = item.get("content"); // Tavily 萃取出的相關內容摘要
                    String title = titleObj == null ? null : titleObj.toString();
                    String url = urlObj == null ? null : urlObj.toString();
                    String snippet = contentObj == null ? "" : contentObj.toString();
                    if (title != null && !title.isEmpty() && url != null && !url.isEmpty()) {
                        hits.add(new Hit(title, url, snippet));
                    }
                }
            }
        }

        return hits;
    }
}