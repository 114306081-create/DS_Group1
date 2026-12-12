package com.example.demo.model;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;

// 運用 HW5 的堆疊概念解析 HTML：追蹤目前位於哪些標籤之內，只擷取使用者看得到的文字
public class VisibleTextExtractor {
    private static final Set<String> HIDDEN = Set.of("noscript", "svg", "template", "iframe", "head");
    private static final Set<String> VOID = Set.of("meta", "link", "br", "hr", "img", "input",
            "area", "base", "col", "embed", "source", "track", "wbr", "param");

    public final String title;     // <title> 內的文字
    public final String headings;  // <h1>~<h3> 內的文字
    public final String body;      // 所有看得到的文字（不含 script、style、導覽用的隱藏標籤）

    private VisibleTextExtractor(String title, String headings, String body) {
        this.title = title;
        this.headings = headings;
        this.body = body;
    }

    // 標題 + 內文，供計算字數與 Stage 4 使用
    public String all() {
        return title + " " + body;
    }

    public static VisibleTextExtractor parse(String html) {
        if (html == null) {
            return new VisibleTextExtractor("", "", "");
        }
        StringBuilder title = new StringBuilder();
        StringBuilder headings = new StringBuilder();
        StringBuilder body = new StringBuilder();
        Deque<String> stack = new ArrayDeque<>();

        int i = 0;
        int n = html.length();
        while (i < n) {
            if (html.charAt(i) == '<') {
                if (html.startsWith("<!--", i)) { // 註解整段略過
                    int end = html.indexOf("-->", i + 4);
                    i = end < 0 ? n : end + 3;
                    continue;
                }
                int j = html.indexOf('>', i);
                if (j < 0) {
                    break;
                }
                String tag = html.substring(i + 1, j).trim();
                i = j + 1;
                if (tag.isEmpty() || tag.charAt(0) == '!' || tag.charAt(0) == '?') {
                    continue; // <!doctype> 或 <?xml>
                }

                boolean closing = tag.charAt(0) == '/';
                boolean selfClosing = tag.endsWith("/");
                String name = tagName(closing ? tag.substring(1) : tag);

                if (closing) {
                    // pop 直到找到對應的開始標籤（容忍沒有正確結束的標籤）
                    if (stack.contains(name)) {
                        while (!stack.isEmpty()) {
                            if (stack.pop().equals(name)) {
                                break;
                            }
                        }
                    }
                } else if (!selfClosing && !VOID.contains(name)) {
                    if (name.equals("script") || name.equals("style")) {
                        i = skipRawText(html, i, name); // 程式碼與樣式整段略過
                    } else {
                        if (name.equals("body")) {
                            stack.remove("head"); // 避免 head 沒有結束而把整頁當成隱藏
                        }
                        stack.push(name);
                    }
                }
            } else {
                int k = html.indexOf('<', i);
                if (k < 0) {
                    k = n;
                }
                String text = decode(html.substring(i, k)).trim();
                i = k;
                if (text.isEmpty()) {
                    continue;
                }

                boolean inTitle = false;
                boolean inHeading = false;
                boolean hidden = false;
                for (String t : stack) {
                    if (t.equals("title")) {
                        inTitle = true;
                    } else if (t.equals("h1") || t.equals("h2") || t.equals("h3")) {
                        inHeading = true;
                    } else if (HIDDEN.contains(t)) {
                        hidden = true;
                    }
                }

                if (inTitle) {
                    title.append(text).append(' ');
                } else if (!hidden) {
                    body.append(text).append(' ');
                    if (inHeading) {
                        headings.append(text).append(' ');
                    }
                }
            }
        }
        return new VisibleTextExtractor(title.toString(), headings.toString(), body.toString());
    }

    private static String tagName(String s) {
        int e = 0;
        while (e < s.length() && !Character.isWhitespace(s.charAt(e)) && s.charAt(e) != '/') {
            e++;
        }
        return s.substring(0, e).toLowerCase();
    }

    // script、style 裡可能含有 < 符號，所以直接跳到對應的結束標籤
    private static int skipRawText(String html, int from, String name) {
        String close = "</" + name;
        int p = from;
        while (true) {
            int k = html.indexOf('<', p);
            if (k < 0) {
                return html.length();
            }
            if (html.regionMatches(true, k, close, 0, close.length())) {
                int e = html.indexOf('>', k);
                return e < 0 ? html.length() : e + 1;
            }
            p = k + 1;
        }
    }

    private static String decode(String s) {
        return s.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&");
    }

    // script 裡的演唱會不應該被算進來
    public static void main(String[] args) {
        String html = "<html><head><title>aespa 演唱會</title><script>var a='演唱會演唱會';</script></head>"
                + "<body><h1>售票資訊</h1><p>票價 <b>3800</b></p><!-- 註解演唱會 --></body></html>";
        VisibleTextExtractor v = parse(html);
        System.out.println("title    = " + v.title);
        System.out.println("headings = " + v.headings);
        System.out.println("body     = " + v.body);
    }
}