package com.example.demo.controller;
import com.example.demo.model.ShowSchedule;
import com.example.demo.model.WebPage;

import com.example.demo.model.WebTree;
import com.example.demo.service.SearchEngineService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
public class SearchController {

    @Autowired
    private SearchEngineService searchEngineService;

        @GetMapping("/api/search")
        public List<Map<String, Object>> search(@RequestParam("query") String query,
                    @RequestParam(value = "location", required = false, defaultValue = "") String location) {
        List<WebTree> rankedTrees = searchEngineService.searchAndRank(query, location);

        List<Map<String, Object>> results = new ArrayList<>();
        for (WebTree tree : rankedTrees) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("title", tree.root.webPage.name);
            item.put("url", tree.root.webPage.url);
            item.put("score", String.format("%.1f", tree.getFinalSiteScore()));

            // 從網頁文字找出所有場次（日期 + 地點），顯示在每個搜尋結果下方
            WebPage page = tree.root.webPage;
            List<Map<String, String>> shows = new ArrayList<>();
            for (ShowSchedule.Show show : ShowSchedule.extract(page.name + " " + page.content + " " + page.snippet)) {
                Map<String, String> s = new LinkedHashMap<>();
                s.put("date", show.date.toString()); // 例如 2026-12-13
                s.put("place", show.place);          // 例如 臺北小巨蛋
                shows.add(s);
            }
            item.put("shows", shows);
            results.add(item);
        }
        return results;
    }
}