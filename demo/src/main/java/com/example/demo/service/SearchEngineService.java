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
import com.example.demo.model.WordCounter;
import com.example.demo.model.WebPage;
import com.example.demo.model.ShowSchedule;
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
        keywords.add(new Keywords(rawQuery, 100.0, true));   // B：藝人名只看有沒有出現
        if (!loc.isEmpty()) {
            keywords.add(new Keywords(loc, 50.0, true));
        }

        // 第一輪
        System.out.println("====== 第一輪分析開始 (Stage 3 Initial Search) ======");
        List<WebTree> firstRound = runStage3Analysis(searchBase, keywords);
        List<WebTree> firstRanked = filterAndSort(firstRound, rawQuery, loc);
        if (firstRanked.isEmpty()) {
            return firstRanked;
        }

        // Stage 4 萃取相關關鍵字
        System.out.println("====== Stage 4 開始萃取相關關鍵字 (Derive Relative Keywords) ======");
        List<Keywords> relativeKeywords = deriveRelativeKeywords(firstRanked, keywords);
        if (relativeKeywords.isEmpty()) {
            System.out.println("未發現額外高頻關鍵字，直接回傳第一輪結果");
            return promoteOfficial(firstRanked);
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

        List<WebTree> finalTrees = promoteOfficial(filterAndSort(all, rawQuery, loc));
        printFinalResults(finalTrees);
        return finalTrees;
    }

    // Stage 3：搜尋 -> 建樹 -> 計分。這裡不過濾，回傳全部，由 filterAndSort 統一篩選
    private List<WebTree> runStage3Analysis(String queryBase, ArrayList<Keywords> keywords) {
        List<WebTree> trees = new ArrayList<>();
        try {
            // 搜尋年份跟著今天走：10 月以後只搜明年，否則今年＋明年
            java.time.LocalDate now = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Taipei"));
            String years = now.getMonthValue() >= 10
                    ? String.valueOf(now.getYear() + 1)
                    : now.getYear() + " " + (now.getYear() + 1);
            String concertQuery = queryBase + " 演唱會 售票 concert " + years;
            System.out.println("送出搜尋 -> " + concertQuery);

            // 第 3 點：改用 searchWithSnippets，抓不到網頁時才有摘要可以評分
            List<Hit> hits = new ArrayList<>(tavilySearchService.searchWithSnippets(concertQuery));
            System.out.println("Tavily 搜尋到 " + hits.size() + " 個網站");

            // 補搜：只在官方售票平台內搜尋（一般搜尋常撈不到官售頁），網址去重後併入
            List<String> officialDomains = new ArrayList<>(OFFICIAL_TICKET_DOMAINS);
            String nextYear = String.valueOf(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Taipei")).getYear() + 1);
            List<Hit> officialHits = tavilySearchService.searchInDomains(queryBase + " " + nextYear + " 演唱會 售票", officialDomains);
            if (officialHits.isEmpty()) {
                // 帶地名查不到時，放寬成只用藝人名再查一次
                // 藝人名取關鍵字表裡的藝人（不能用 split 取第一個字：「Maroon 5」會變成「Maroon」）
                String artistOnly = queryBase;
                for (Keywords kw : keywords) { if (kw.presenceOnly && kw.weight >= 100) { artistOnly = kw.name; break; } }
                officialHits = tavilySearchService.searchInDomains(artistOnly + " 演唱會", officialDomains);
            }
            for (Hit h : officialHits) System.out.println("  官方售票平台命中 -> " + h.url);
            Set<String> seenUrls = new java.util.HashSet<>();
            for (Hit h : hits) seenUrls.add(h.url);
            int added = 0;
            for (Hit h : officialHits) {
                if (seenUrls.add(h.url)) { hits.add(h); added++; }
            }
            System.out.println("官方售票平台補搜 -> 新增 " + added + " 個網站");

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

    // ===== 官方售票平台：優先排在前面 =====
    // 官方售票網常有反爬蟲，只能用摘要評分，分數天生偏低，所以不能只靠關鍵字分數排名
    private static final Set<String> OFFICIAL_TICKET_DOMAINS = Set.of(
        "tixcraft.com", "kktix.com", "kktix.cc", "ibon.com.tw", "kham.com.tw",
        "ticket.com.tw", "ticketplus.com.tw", "udnfunlife.com", "opentix.life", "famiticket.com.tw",
        "livenation.com", "livenation.com.tw", "livenation.hk", "livenation.my", "livenation.asia",
        "ticketmaster.com", "ticketmaster.ca", "ticketmaster.co.uk", "ticketmaster.de", "ticketmaster.fr",
        "ticketmaster.it", "ticketmaster.es", "ticketmaster.com.au", "ticketmaster.sg", "ticketmaster.hk");

    private boolean isOfficialTicketing(String url) {
        try {
            String host = new URI(url).getHost();
            if (host == null) return false;
            host = host.toLowerCase();
            if (host.startsWith("www.")) host = host.substring(4);
            for (String d : OFFICIAL_TICKET_DOMAINS) {
                if (host.equals(d) || host.endsWith("." + d)) return true;
            }
        } catch (Exception e) {
            // 網址格式錯誤就當作不是官方
        }
        return false;
    }

    // 官方售票頁排前面（各組內部仍依分數由高到低），其餘維持原本順序
    private List<WebTree> promoteOfficial(List<WebTree> sorted) {
        List<WebTree> official = new ArrayList<>();
        List<WebTree> others = new ArrayList<>();
        for (WebTree t : sorted) {
            // 已結束的官售頁不往前推，避免過期場次排第一
            if (t.officialEvent && t.timeliness >= 0) official.add(t); else others.add(t);
        }
        official.addAll(others);
        return official;
    }

    // 用 ShowSchedule 從頁面擷取場次：1 = 有未來場次，-1 = 場次全部已結束，0 = 找不到場次
    private int timeliness(WebTree tree) {
        WebPage page = tree.root.webPage;
        String text = (page.name == null ? "" : page.name) + " " + page.content + " " + page.snippet;
        List<ShowSchedule.Show> shows = ShowSchedule.extract(text);
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Taipei"));
        if (shows.isEmpty()) {
            // 備案：擷取不到場次時，比較「明年」與「往年」年份出現的次數
            String lower = text.toLowerCase();
            int y = today.getYear();
            int next = WordCounter.countIn(lower, String.valueOf(y + 1));
            int past = 0;
            for (int old = y - 10; old < y; old++) past += WordCounter.countIn(lower, String.valueOf(old));
            if (past >= 2 && past > next * 2) return -1;   // 往年明顯比較多 -> 視為過季
            if (next >= 2 && next >= past) return 1;
            return 0;
        }
        for (ShowSchedule.Show show : shows) {
            if (!show.date.isBefore(today)) return 1;
        }
        return -1;
    }

        // 必須提到歌手、不是多藝人綜合整理網站，而且分數大於 0 (取分規則)
    private List<WebTree> filterAndSort(List<WebTree> trees, String artist, String loc) {
        List<WebTree> candidates = new ArrayList<>();
        double best = 0;
        for (WebTree tree : trees) {
            tree.penaltyFactor = roundupFactor(tree, artist);
            tree.timeliness = timeliness(tree);
            if (tree.timeliness < 0) {
                tree.penaltyFactor *= 0.2;   // 場次全部已經結束（或往年年份明顯較多）
            } else if (tree.timeliness > 0) {
                tree.penaltyFactor *= 1.5;   // 有即將舉行的場次
            }
            WebPage page = tree.root.webPage;
            tree.officialEvent = isOfficialTicketing(page.url)
                    && containsAllTokens(page.name == null ? "" : page.name, artist);
            // 有輸入地點時，頁面一定要提到這個地點（含別名，例如 首爾 / Seoul / 서울）
            if (!loc.isEmpty() && !mentionsLocation(tree, loc)) continue;
            if (tree.penaltyFactor > 0 && mentionsArtist(tree, artist) && tree.getFinalSiteScore() > 0) {
                candidates.add(tree);
                best = Math.max(best, tree.getFinalSiteScore());
            }
        }
        // C：門檻改成相對值，保留分數 >= 第一名 10% 的網站；標題就是這位藝人的官方售票頁只要分數 > 0 就保留
        double cutoff = best * 0.10;
        List<WebTree> result = new ArrayList<>();
        for (WebTree tree : candidates) {
            if (tree.officialEvent || tree.getFinalSiteScore() >= cutoff) {
                result.add(tree);
            }
        }
        result.sort((a, b) -> Double.compare(b.getFinalSiteScore(), a.getFinalSiteScore()));
        return result;
    }

    // 標題或內容要包含使用者輸入的每一個詞
    private boolean mentionsArtist(WebTree tree, String artist) {
        WebPage page = tree.root.webPage;
        return containsAllTokens((page.name == null ? "" : page.name) + " " + page.content, artist);
    }

    private boolean containsAllTokens(String text, String artist) {
        String lower = text.toLowerCase();
        // 另備一份去掉空白的文字：使用者輸入「icyball冰球樂團」時，網頁寫「icyball 冰球樂團」也算符合
        String compact = lower.replaceAll("\\s+", "");
        for (String token : artist.toLowerCase().split("\\s+")) {
            if (token.isEmpty()) continue;
            // 英數字要整個字符合（IVE 不算 LIVE）；含中文時才允許比對去空白的版本
            boolean ok = WordCounter.countWord(lower, token) > 0
                    || (!token.matches("[a-z0-9 .&'-]+") && compact.contains(token));
            if (!ok) return false;
        }
        return true;
    }

    private boolean mentionsLocation(WebTree tree, String loc) {
        WebPage page = tree.root.webPage;
        String text = ((page.name == null ? "" : page.name) + " " + page.content + " " + page.snippet).toLowerCase();
        Set<String> aliases = ShowSchedule.placeAliases(loc);
        for (String a : aliases) {
            if (WordCounter.countWord(text, a) > 0) return true;
        }
        return false;
    }

    // ===== 多藝人綜合整理網站的判斷 =====

    // 標題像「總整理、懶人包、12月演唱會、2027 下半年演唱會…」
    private static final Pattern ROUNDUP_TITLE = Pattern.compile(
            "整理|懶人包|一覽|整理|清單|行事曆|月曆|大全|盤點|彙整|合集|列表|時間表|卡司|陣容|必看|推薦|更新|持續|持續更新|一次看"
            + "|上半年|下半年|年度|\\d{1,2}\\s*月\\s*(份)?\\s*演唱會|20\\d{2}\\s*(年)?\\s*演唱會"
            + "|concerts? in|concert calendar|tour dates 20|lineup|line-up");
    private static final Pattern BANNED_TITLE = Pattern.compile("持續更新|行事曆|行事曆|華語|歌手|2016|2017|2018|2019|2020|2021|2022|2023|2024|2025");
    // 網址像列表頁：/calendar、/events、/category/、/tag/…
    private static final Pattern LISTING_URL = Pattern.compile(
            "/(calendar|events|event-list|concerts|list|schedule|archive|search)/?($|\\?)|/(category|categories|tag|tags)/");

    // 回傳分數倍率：1 = 正常，0.2 / 0.3 = 扣分，0 = 排除
    private double roundupFactor(WebTree tree, String artist) {
        WebPage page = tree.root.webPage;
        String title = page.name == null ? "" : page.name;
        String content = page.content == null ? "" : page.content.toLowerCase();
        boolean titleHasArtist = containsAllTokens(title, artist);
    if (BANNED_TITLE.matcher(title.toLowerCase()).find()) {
            System.out.println("排除（標題有禁用詞）-> " + title);
            return 0.0;
        }    

        // 規則 1：標題像總整理，而且標題沒有這位藝人 -> 排除
        // （「aespa 台北演唱會懶人包」標題有藝人，是專門介紹這場的，會保留）
        if (!titleHasArtist && ROUNDUP_TITLE.matcher(title.toLowerCase()).find()) {
            System.out.println("排除綜合整理網站（標題）-> " + title);
            return 0.0;
        }

        // 規則 2：網址是列表頁，而且標題沒有這位藝人 -> 排除
        if (!titleHasArtist && LISTING_URL.matcher(page.url.toLowerCase()).find()) {
            System.out.println("排除綜合整理網站（網址是列表頁）-> " + page.url);
            return 0.0;
        }

        // 這位藝人在內文出現幾次
        int artistCount = Integer.MAX_VALUE;
        for (String token : artist.toLowerCase().split("\\s+")) {
            if (!token.isEmpty()) artistCount = Math.min(artistCount, WordCounter.countWord(content, token));
        }
        // 「演唱會、concert」在內文出現幾次
        int concertCount = WordCounter.countIn(content, "演唱會") + WordCounter.countIn(content, "concert");

        // 規則 3：「演唱會」出現的次數遠多於這位藝人 -> 內文在介紹很多場別人的演唱會 (標題有藝人時門檻放寬）
        int ratio = titleHasArtist ? 8 : 5;
        if (concertCount >= 10 && concertCount >= Math.max(artistCount, 1) * ratio) {
            System.out.println("疑似為綜合整理網站，分數打兩折 -> " + title
                    + "（演唱會 " + concertCount + " 次，藝人 " + artistCount + " 次）");
            return 0.2;
        }

        // 規則 4：標題沒有藝人、內文很長，但藝人只被提到幾次 -> 多半是很多藝人的列表
        if (!titleHasArtist && content.length() > 3000 && artistCount <= 3) {
            System.out.println("疑似為綜合整理網站，分數打三折 -> " + title + "（藝人只出現 " + artistCount + " 次）");
            return 0.3;
        }
        return 1.0;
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
            // 包含地名的詞（「台北場」「高雄巨蛋」「seoul」）不用：拿去第二輪搜尋會把結果帶到別的城市
            if (!skip && ShowSchedule.containsPlace(newTerm)) {
                System.out.println("Stage 4 略過含地名的詞 -> " + newTerm);
                skip = true;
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
        addTimeKeywords(keywords);
        addBatch(keywords, 50.0, "售票時間", "開賣", "預售", "購票", "票價", "座位圖", "實名制",
             "加場", "場次", "演出日期", "演出時間", "演出地點", "主辦單位", "VIP區", "身障席");
        // 售票平台
        addBatch(keywords, 40.0, "拓元", "tixCraft", "KKTIX", "寬宏", "年代售票", "ibon售票", "Live Nation");
        // 場館
        addBatch(keywords, 30.0, "臺北小巨蛋", "台北小巨蛋", "臺北大巨蛋", "台北大巨蛋", "高雄巨蛋", "高雄國家體育場", "dome", "arena", "stadium");
        // 演唱會
        addBatch(keywords, 10.0, "演唱會", "巡迴", "見面會", "world tour", "tour", "concert", "fanmeeting", "tickets");
        addBatch(keywords, -40.0, "演出結束");

        // 次相關
        addBatch(keywords, -20.0, "專輯", "歌詞", "單曲", "新歌", "排行榜");

        // 完全不相關
        addBatch(keywords, -100.0, "訂房", "住宿", "飯店", "民宿", "機票", "優惠碼", "折扣碼", "緋聞", "八卦");
        return keywords;
    }

    // 依「今天」動態產生年份 / 月份權重，不寫死年份：
    //   明年        -> +30（最可能是即將開唱的場次）
    //   今年        -> 上半年 +10、下半年 0、10 月以後 -10（年底時今年的場次多半已結束）
    //   今年已過的月份 -> -20（例如今天 12 月，「2026年3月」扣分）
    //   往年（10 年內） -> -60
    private void addTimeKeywords(List<Keywords> keywords) {
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Taipei"));
        int y = today.getYear();
        int m = today.getMonthValue();

        addBatch(keywords, 30.0, String.valueOf(y + 1));
        double thisYear = m <= 6 ? 10.0 : (m <= 9 ? 0.0 : -10.0);
        if (thisYear != 0) addBatch(keywords, thisYear, String.valueOf(y));

        for (int past = 1; past < m; past++) {
            addBatch(keywords, -20.0, y + "年" + past + "月");
        }
        for (int old = y - 10; old < y; old++) {
            addBatch(keywords, -60.0, String.valueOf(old));
        }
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