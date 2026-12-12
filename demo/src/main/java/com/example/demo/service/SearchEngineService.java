package com.example.demo.service;

import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.LinkedHashMap;
import com.example.demo.service.TavilySearchService.Hit;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.example.demo.model.Keywords;
import com.example.demo.model.WebPage;
import com.example.demo.model.WebTree;

@Service
public class SearchEngineService {

    @Autowired
    private TavilySearchService tavilySearchService;

    // 很多網站上有 但跟演唱會關聯性不高的詞
    private static final Set<String> chinese_stop_words = Set.of(
        "首頁", "會員", "隱私", "服務", "相關", "更多", "我們", "關於",
         "網站", "資訊", "新聞", "最新", "分享", "搜尋", "客服", "條款", "政策",
        "版權", "所有", "公司", "查看", "點擊", "如果", "訂閱", "下載", "購物車",
        "常見問題", "使用", "提供", "以上", "以下", "請於", "本站", "進行", "目前");

    private static final Set<String> english_stop_words = Set.of(
        "the", "and", "for", "with", "you", "your", "are", "was", "will", "this", "that",
        "from", "have", "has", "not", "but", "all", "can", "our", "more", "about", "into",
        "home", "login", "sign", "menu", "search", "privacy", "policy", "cookie", "cookies",
        "terms", "contact", "copyright", "rights", "reserved", "share", "follow", "news",
        "click", "here", "read", "view", "page", "site", "website", "app", "download",
        "facebook", "instagram", "twitter", "youtube", "line", "email", "account", "cart",
        "https", "http", "www", "com", "html");


           public List<WebTree> searchAndRank(String searchKeyword, String location) {
        String rawQuery = searchKeyword == null ? "" : searchKeyword.trim();
        if (rawQuery.isEmpty()) {
            return new ArrayList<>();
        }

        String loc = location == null ? "" : location.trim();
        String searchBase = loc.isEmpty() ? rawQuery : rawQuery + " " + loc;

        ArrayList<Keywords> keywords = initDefaultKeywords();
        keywords.add(new Keywords(rawQuery, 200.0));
        if (!loc.isEmpty()) {
            keywords.add(new Keywords(loc, 80.0));
        }

        // 第一輪
        System.out.println("====== 第一輪分析開始 (Stage 3 Initial Search) ======");
        List<WebTree> firstRound = runStage3Analysis(searchBase, keywords);
        List<WebTree> firstRanked = filterAndSort(firstRound, rawQuery);
        if (firstRanked.isEmpty()) {
            return firstRanked;
        }

        // Stage 4 萃取相關關鍵字
        System.out.println("====== Stage 4 開始萃取相關關鍵字 (Derive Relative Keywords) ======");
        List<Keywords> relativeKeywords = deriveRelativeKeywords(firstRanked, keywords);
        if (relativeKeywords.isEmpty()) {
            System.out.println("未發現額外高頻關鍵字，直接回傳第一輪結果");
            return firstRanked;
        }

        // 新詞全部拿來計分，但搜尋字串只加最可靠的 1 個
        keywords.addAll(relativeKeywords);
        String expandedQuery = searchBase + " " + relativeKeywords.get(0).name;

        // 第二輪
        System.out.println("====== 第二輪迭代分析開始 (Stage 4 Iterative Stage 3) ======");
        List<WebTree> secondRound = runStage3Analysis(expandedQuery, keywords);

        // 第 5 點：兩輪結果合併，用 URL 去重（第一輪優先保留）
        Map<String, WebTree> merged = new LinkedHashMap<>();
        for (WebTree t : firstRound) merged.putIfAbsent(t.root.webPage.url, t);
        for (WebTree t : secondRound) merged.putIfAbsent(t.root.webPage.url, t);

        // 用最終的關鍵字表重新計分（網頁內容已經快取在 WordCounter，不會重新連線）
        List<WebTree> all = new ArrayList<>();
        for (WebTree t : merged.values()) {
            try {
                t.setPostOrderScore(keywords);
                all.add(t);
            } catch (Exception e) {
                System.err.println("重新計分失敗 (" + t.root.webPage.url + ") - " + e.getMessage());
            }
        }

        List<WebTree> finalTrees = filterAndSort(all, rawQuery);
        printFinalResults(finalTrees);
        return finalTrees;
    }

    // Stage 3：搜尋 -> 建樹 -> 計分。這裡不過濾，回傳全部，由 filterAndSort 統一篩選
    private List<WebTree> runStage3Analysis(String queryBase, ArrayList<Keywords> keywords) {
        List<WebTree> trees = new ArrayList<>();
        try {
            String concertQuery = queryBase + " 演唱會 售票 2026 2027";
            System.out.println("送出搜尋 -> " + concertQuery);

            // 第 3 點：改用 searchWithSnippets，抓不到網頁時才有摘要可以評分
            List<Hit> hits = tavilySearchService.searchWithSnippets(concertQuery);
            System.out.println("Tavily 搜尋到 " + hits.size() + " 個網站");

            // 同時分析最多 10 個網站，每個網站最多等 15 秒
            ExecutorService pool = Executors.newFixedThreadPool(10);
            try {
                List<Future<WebTree>> futures = new ArrayList<>();
                for (Hit hit : hits) {
                    futures.add(pool.submit(() -> {
                        WebTree tree = new WebTree(new WebPage(hit.url, hit.title, hit.snippet));
                        tree.buildTree(1, 3, keywords);   // 深度 1、最多 3 個相關子頁
                        tree.setPostOrderScore(keywords);
                        return tree;
                    }));
                }
                for (int i = 0; i < futures.size(); i++) {
                    try {
                        trees.add(futures.get(i).get(15, TimeUnit.SECONDS));
                    } catch (Exception siteEx) {
                        futures.get(i).cancel(true);
                        System.err.println("分析單一網站失敗 (" + hits.get(i).url + ") - " + siteEx.getMessage());
                    }
                }
            } finally {
                pool.shutdownNow();
            }
        } catch (Exception e) {
            System.err.println("Stage 3 執行過程發生錯誤 - " + e.getMessage());
        }
        return trees;
    }

    // 必須提到歌手，而且分數大於 0 (取分規則)
    private List<WebTree> filterAndSort(List<WebTree> trees, String artist) {
        List<WebTree> result = new ArrayList<>();
        for (WebTree tree : trees) {
            if (mentionsArtist(tree, artist) && tree.getFinalSiteScore() > 0) {
                result.add(tree);
            }
        }
        result.sort((a, b) -> Double.compare(b.getFinalSiteScore(), a.getFinalSiteScore()));
        return result;
    }

    // 標題或內容要包含使用者輸入的每一個詞
    private boolean mentionsArtist(WebTree tree, String artist) {
        WebPage page = tree.root.webPage;
        String text = ((page.name == null ? "" : page.name) + " " + page.content).toLowerCase();
        for (String token : artist.toLowerCase().split("\\s+")) {
            if (!token.isEmpty() && !text.contains(token)) {
                return false;
            }
        }
        return true;
    }

    // Stage 4 關鍵字萃取器（直接過濾重疊詞、無輔助方法、自動遞補找滿 3 個）
    private List<Keywords> deriveRelativeKeywords(List<WebTree> topTrees, List<Keywords> existingKeywords) {
        List<String> knownTerms = new ArrayList<>();
        for (Keywords kw : existingKeywords) {
            knownTerms.add(kw.name.toLowerCase());
        }

        Map<String, Integer> docFreq = new HashMap<>();   // 這個詞出現在幾個不同網站
        Map<String, Integer> totalFreq = new HashMap<>(); // 這個詞總共出現幾次
        Pattern chineseRun = Pattern.compile("[\\u4e00-\\u9fa5]+");

        // 只取前 5 個網站，避免太多網站導致計算量過大
        int limit = Math.min(5, topTrees.size());
        for (int i = 0; i < limit; i++) {
            WebPage page = topTrees.get(i).root.webPage;
            String text = (page.name == null ? "" : page.name) + " " + page.content;

            // 這個網站內每個 2~4 字詞的出現次數
            Map<String, Integer> local = new HashMap<>();
            Matcher m = chineseRun.matcher(text);
            while (m.find()) {
                String run = m.group();
                for (int len = 2; len <= 4; len++) {
                    for (int s = 0; s + len <= run.length(); s++) {
                        local.merge(run.substring(s, s + len), 1, Integer::sum);
                    }
                }
            }

            // 英文：抓「連續的英文單字」，統計單字和兩個字的詞組
            Matcher en = Pattern.compile("[A-Za-z][A-Za-z0-9'&-]*(?:\\s+[A-Za-z][A-Za-z0-9'&-]*)*").matcher(text);
            while (en.find()) {
                String[] words = en.group().toLowerCase().split("\\s+");
                for (int w = 0; w < words.length; w++) {
                    String w1 = words[w];
                    boolean ok1 = w1.length() >= 3 && !english_stop_words.contains(w1);
                    if (ok1) {
                        local.merge(w1, 1, Integer::sum);                       // 單字
                    }
                    if (w + 1 < words.length) {
                        String w2 = words[w + 1];
                        boolean ok2 = w2.length() >= 3 && !english_stop_words.contains(w2);
                        if (ok1 && ok2) {
                            local.merge(w1 + " " + w2, 1, Integer::sum);        // 兩字詞組
                        }
                    }
                }
            }

            for (Map.Entry<String, Integer> e : local.entrySet()) {
                docFreq.merge(e.getKey(), 1, Integer::sum);
                totalFreq.merge(e.getKey(), e.getValue(), Integer::sum);
            }
        }

        // 至少要在 2 個不同網站出現（只有 1 個網站時放寬為 1）
        int minDocs = Math.min(2, limit);

        // Max-Heap：先比出現在幾個網站，一樣多再比總次數
        PriorityQueue<String> maxHeap = new PriorityQueue<>((a, b) -> {
            int c = docFreq.get(b) - docFreq.get(a);
            return c != 0 ? c : totalFreq.get(b) - totalFreq.get(a);
        });
        for (String term : docFreq.keySet()) {
            if (docFreq.get(term) >= minDocs && totalFreq.get(term) >= 2) {
                maxHeap.add(term);
            }
        }

        List<Keywords> derivedList = new ArrayList<>();
        while (!maxHeap.isEmpty() && derivedList.size() < 3) {
            String newTerm = maxHeap.poll();

            // 跟已知關鍵字或停用詞重疊就跳過（例如「會員登入」包含「會員」）
            boolean skip = false;
            for (String existing : knownTerms) {
                if (newTerm.contains(existing) || existing.contains(newTerm)) { skip = true; break; }
            }
            for (String stop : chinese_stop_words) {
                if (newTerm.contains(stop)) { skip = true; break; }
            }
            if (skip) continue;

            // 出現在越多網站權重越高：2 個網站 10 分，最高 25 分
            int docs = docFreq.get(newTerm);
            double dynamicWeight = Math.min(docs * 5.0, 25.0);
            derivedList.add(new Keywords(newTerm, dynamicWeight));
            knownTerms.add(newTerm);

            System.out.println("Stage 4 萃取出相關關鍵字 -> " + newTerm
                    + " (出現在 " + docs + " 個網站, 共 " + totalFreq.get(newTerm) + " 次, 權重 " + dynamicWeight + ")");
        }
        return derivedList;
    }

    // 關鍵字權重表（包含過期年份扣分機制）
    private ArrayList<Keywords> initDefaultKeywords() {
        ArrayList<Keywords> keywords = new ArrayList<>();
        addBatch(keywords, 10.0, "2026", "2027");
        addBatch(keywords, 50.0, "售票時間", "開賣", "預售", "購票", "票價", "座位圖", "實名制",
             "加場", "場次", "演出日期", "演出時間", "演出地點", "主辦單位", "VIP區", "身障席");
        // 售票平台
        addBatch(keywords, 40.0, "拓元", "tixCraft", "KKTIX", "寬宏", "年代售票", "ibon售票", "Live Nation");
        // 場館
        addBatch(keywords, 30.0, "臺北小巨蛋", "台北小巨蛋", "臺北大巨蛋", "台北大巨蛋", "高雄巨蛋", "高雄國家體育場", "dome", "arena", "stadium");
        // 演唱會
        addBatch(keywords, 10.0, "演唱會", "巡迴", "見面會", "world tour", "tour", "concert", "fanmeeting", "tickets");
        addBatch(keywords, -60.0, "2025", "2024", "2023", "2022", "2021", "2020", "2019", "2018", "2017", "2016");
        addBatch(keywords, -40.0, "演出結束");
        addBatch(keywords, -20.0, "2026年1月", "2026年2月", "2026年3月", "2026年4月", "2026年5月",
             "2026年6月", "2026年7月", "2026年8月", "2026年9月", "2026年10月");

        // 次相關
        addBatch(keywords, -20.0, "專輯", "歌詞", "單曲", "新歌", "排行榜");

        // 完全不相關
        addBatch(keywords, -100.0, "訂房", "住宿", "飯店", "民宿", "機票", "優惠碼", "折扣碼", "緋聞", "八卦");
        return keywords;
    }

    private void addBatch(List<Keywords> list, double weight, String... words) {
        for (String word : words) {
            list.add(new Keywords(word, weight));
        }
    }    
    
    private void printFinalResults(List<WebTree> trees) {
        System.out.println("---- Stage 4 最終排名結果 -----");
        for (int i = 0; i < trees.size(); i++) {
            WebTree tree = trees.get(i);
            System.out.println("\nRank " + (i + 1) + " - " + tree.root.webPage.name
                    + "\n| Average Site Score - " + tree.getFinalSiteScore()
                    + " (Total Pages - " + tree.root.getTreeSize() + ")"
                    + "\n| URL - " + tree.root.webPage.url);
            System.out.println("網站樹狀結構");
            tree.printTree();
            System.out.println("--------------------------------------------------");
        }
    }
}