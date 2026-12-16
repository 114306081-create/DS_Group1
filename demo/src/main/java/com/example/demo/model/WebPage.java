package com.example.demo.model;

import java.io.IOException;
import java.util.ArrayList;

public class WebPage {
    public String url;
    public String name;
    public WordCounter counter;
    public double score;
    public String content = "";         // 看得到的文字（標題 + 內文），供 Stage 4 使用
    public String snippet = "";         // Tavily 提供的內容摘要，抓不到網頁時當備案
    public boolean fetchFailed = false; // 是否無法讀取網頁內容

    private static final int title_boost = 3;   // 出現在 <title> 的關鍵字加權倍數
    private static final int heading_boost = 2; // 出現在 <h1>~<h3> 的關鍵字加權倍數

    public WebPage(String url, String name) {
        this(url, name, "");
    }

    public WebPage(String url, String name, String snippet) {
        this.url = url;
        this.name = name;
        this.snippet = snippet == null ? "" : snippet;
        this.counter = new WordCounter(url);
        this.score = 0.0;
    }

    public void setScore(ArrayList<Keywords> keywords) throws IOException {
        // 讀不到網頁時，改用標題 + Tavily 摘要，避免被擋的網站直接 0 分
        String raw = counter.getContent();
        if (raw.isEmpty()) {
            this.fetchFailed = true;
            if (!this.snippet.isEmpty()) {
                counter.setContent(this.name + " " + this.snippet);
            }
        }

        // 只取使用者看得到的文字，script、style、註解裡的字不計分
        VisibleTextExtractor text = VisibleTextExtractor.parse(counter.getContent());
        this.content = text.all();

        double rawscore = 0.0;
        
        for (Keywords keyword : keywords) {
            if (keyword.presenceOnly) {
                // 內文有出現 +1 倍、標題有出現再 +1 倍，最多 2 倍權重，不因重複次數變大
                int hits = (WordCounter.countWord(text.body, keyword.name) > 0 ? 1 : 0)
                         + (WordCounter.countWord(text.title, keyword.name) > 0 ? 1 : 0);
                rawscore += hits * keyword.weight;
                continue;
            }
            boolean negative = keyword.weight < 0;
        // 扣分詞只要出現就扣，但最多算 1~2 次，避免因同一個扣分詞重錄出現扣太多次分
            int bodyCount = Math.min(WordCounter.countIn(text.body, keyword.name), negative ? 2 : 10);
            int titleCount = Math.min(WordCounter.countIn(text.title, keyword.name), negative ? 1 : 2);
            int headingCount = Math.min(WordCounter.countIn(text.headings, keyword.name), negative ? 1 : 3);
            rawscore += (bodyCount + titleCount * title_boost + headingCount * heading_boost) * keyword.weight;
        }

        int totalWords = this.content.length();

        if (totalWords < 10) { // 總字數小於 10，直接使用 rawscore
            this.score = rawscore;
        } else {
            this.score = rawscore / Math.log10(totalWords); // 避免文章本身字數長而導致分數偏高
        }
    }
}