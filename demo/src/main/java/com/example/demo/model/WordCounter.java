package com.example.demo.model;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.net.URLConnection;
import java.util.Scanner;
import org.jsoup.Jsoup;

public class WordCounter {
    private String urlStr;
    private String content;

    // 抓取網頁內容並轉為字串
         public WordCounter(String urlStr) {
        this.urlStr = urlStr;
    }

    // 改用 Jsoup 抓取：會自動判斷 UTF-8 / Big5 編碼，並設定逾時避免卡住
    private String fetchContent() {
        try {
            return Jsoup.connect(this.urlStr)
                    .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                    .timeout(5000)
                    .get()
                    .outerHtml();
        } catch (Exception e) {
            System.err.println("連線失敗或網址無效：" + e.getMessage());
            return "";
        }
    }

    // 計算關鍵字出現次數
    public int countKeyword(String keyword) {
        if (this.content == null) {
            this.content = fetchContent();
        }

        if (this.content == null || this.content.isEmpty()) { 
            return 0;
        }

        String text = this.content.toLowerCase();
        String target = keyword.toLowerCase();

        int count = 0;
        int index = 0;

        while ((index = text.indexOf(target, index)) != -1) {
            count++;
            index += target.length();
        }

        return count;
    }

    // 網站的總字數
    public int getTotalWordCount() {
        if (this.content == null) {
            this.content = fetchContent();
        }

        if (this.content == null || this.content.isEmpty()) { 
            return 0;
        }

        return this.content.length();
    }

    // 抓不到網頁時，改用外部提供的文字（例如 Tavily 摘要）當作內容
    public void setContent(String text) {
        this.content = text;
    }

    public String getContent() {
        if (this.content == null) {
            this.content = fetchContent();
        }
        return this.content != null ? this.content : "";
    }

    // 英數字的詞要「整個字」比對：IVE 不能算到 LIVE、GIVE 裡面；中文詞維持子字串比對
    public static int countWord(String text, String keyword) {
        if (text == null || text.isEmpty() || keyword == null || keyword.isEmpty()) return 0;
        String k = keyword.toLowerCase().trim();
        if (!k.matches("[a-z0-9 .&'-]+")) return countIn(text, k);
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?<![a-z0-9])" + java.util.regex.Pattern.quote(k) + "(?![a-z0-9])")
                .matcher(text.toLowerCase());
        int c = 0;
        while (m.find()) c++;
        return c;
    }

    public static int countIn(String text, String keyword) {
        if (text == null || text.isEmpty()) return 0;
        String t = text.toLowerCase(), k = keyword.toLowerCase();
    int c = 0, i = 0;
    while ((i = t.indexOf(k, i)) != -1) { c++; i += k.length(); }
        return c;
    }

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        System.out.println("請輸入 URL 與 Keyword (以空格分隔)");

        String url = scanner.next();
        String keyword = scanner.next();

        WordCounter counter = new WordCounter(url);
        int count = counter.countKeyword(keyword);
        int totalWords = counter.getTotalWordCount();

        System.out.println(keyword + " 共出現了 " + count + " 次");
        System.out.println("網站總字數 - " + totalWords);

        scanner.close();
    }
}