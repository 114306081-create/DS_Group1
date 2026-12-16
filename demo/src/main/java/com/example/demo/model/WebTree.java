package com.example.demo.model;

import java.net.URI;
import java.util.List;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

public class WebTree { // 樹狀結構的根節點
    public WebNode root;
    public double penaltyFactor = 1.0;
    public int timeliness = 0;
    public boolean officialEvent = false; // 官方售票平台上、而且標題就是這位藝人的活動頁         // 1 = 有未來場次，-1 = 場次全部已結束，0 = 不確定 // 分數倍率：判斷為多藝人綜合整理網站時會調低

    // 建立樹狀結構 給定根節點的網頁
    public WebTree(WebPage rootPage) {
        this.root = new WebNode(rootPage);
    }

    // 建立樹狀結構 給定根節點的網頁、最大深度、每個節點的最大子節點數量
    public void buildTree(int maxDepth, int maxChildrenPerNode, List<Keywords> keywords) {
        HashSet<String> visitedUrls = new HashSet<>();
        visitedUrls.add(this.root.webPage.url);
        buildTreeRecursive(this.root, 1, maxDepth, maxChildrenPerNode, visitedUrls, keywords);
    }

    private void buildTreeRecursive(WebNode currentNode, int currentDepth, int maxDepth, int maxChildren,
                                    HashSet<String> visited, List<Keywords> keywords) {
        if (currentDepth > maxDepth) return;

        try {
            Document doc = Jsoup.connect(currentNode.webPage.url)
                    .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                    .timeout(3000)
                    .get();

            // 把抓到的 HTML 交給 WordCounter 計分時就不用再連線一次，解決等待時間過長的問題
            currentNode.webPage.counter.setContent(doc.outerHtml());

            String currentHost = hostOf(currentNode.webPage.url);
            int childCount = 0;

            for (Element link : doc.select("a[href]")) {
                if (childCount >= maxChildren) break;

                String subUrl = link.attr("abs:href");
                int hash = subUrl.indexOf('#');          // 去掉 #錨點，避免同一頁算兩次
                if (hash >= 0) subUrl = subUrl.substring(0, hash);

                if (!subUrl.startsWith("http") || visited.contains(subUrl)) continue;
                if (!hostOf(subUrl).equals(currentHost)) continue;   // 只收同一個網站的子頁

                String title = link.text().trim();
                if (!isRelevantLink(title, keywords)) continue;      // 連結文字要含有加分關鍵字

                visited.add(subUrl);
                WebNode childNode = new WebNode(new WebPage(subUrl, title));
                currentNode.addChild(childNode);
                childCount++;

                buildTreeRecursive(childNode, currentDepth + 1, maxDepth, maxChildren, visited, keywords);
            }
        } catch (Exception e) {
            // 連線失敗或超時就略過，計分時會改用 Tavily 摘要
        }
    }

    // 連結文字中只要包含任何一個「加分」關鍵字（歌手名、售票、場次…）就算相關
    private boolean isRelevantLink(String linkText, List<Keywords> keywords) {
        if (linkText.isEmpty()) return false;
        String lower = linkText.toLowerCase();
        for (Keywords kw : keywords) {
            if (kw.weight > 0 && lower.contains(kw.name.toLowerCase())) return true;
        }
        return false;
    }

    private static String hostOf(String url) {
        try {
            String host = new URI(url).getHost();
            if (host == null) return "";
            return host.startsWith("www.") ? host.substring(4) : host;
        } catch (Exception e) {
            return "";
        }
    }

    // 計算整棵樹的節點分數 (包含自身及子樹的累加分數)
    public void setPostOrderScore(ArrayList<Keywords> keywords) throws IOException {
        this.root.setNodeScore(keywords);
    }

    // 整站分數 = 首頁自身分數 + 0.3 × 最好的子頁分數（子頁分數為負時不計）
    public double getFinalSiteScore() {
        double bestChild = 0;
        for (WebNode child : root.children) {
            bestChild = Math.max(bestChild, child.nodeScore);
        }
                return (root.webPage.score + 0.3 * bestChild) * penaltyFactor;
    }

    // 印出整棵樹的結構與節點分數
    public void printTree() {
        printTreeRecursive(this.root, 0); // 從根節點開始遞迴印出樹狀結構
    }

    // 遞迴印出樹狀結構
    private void printTreeRecursive(WebNode node, int depth) {
        StringBuilder indent = new StringBuilder();
        for (int i = 0; i < depth; i++) {
            indent.append("   "); 
        }

        if (depth > 0) {
            indent.append("|_ ");
        }

        System.out.println(indent.toString() + "(" + node.webPage.name + ", Score: " + node.nodeScore + ")");

        for (WebNode child : node.children) {
            printTreeRecursive(child, depth + 1);
        }
    }
}