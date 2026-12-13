# 演唱會搜尋引擎（DS Group 1）

> 資料結構課程小組專案 — *Let's Beat Google!*
> 針對「演唱會資訊」的垂直領域搜尋引擎：先向 Tavily 取得候選網站，再用自訂的整站樹狀計分重新排序，把真正有內容的售票、場館與活動資訊站排到前面，並從多個網站交叉比對出演唱會的日期與地點。

## 專案簡介

一般搜尋引擎搜尋「歌手名 + 演唱會」時，前幾名常是內容空洞的新聞短訊、過期場次、多位藝人的總整理文章或轉載文章。在這份專案中，將會把搜尋 API 當成「海選」，再用針對演唱會領域設計的權重，整站爬取、建樹、計分、重新排名。

## 課程階段對照

| Stage | 內容 | 本專案實作 |
|---|---|---|
| 0 | Keyword Counting | `WordCounter`：以 Jsoup 讀取網頁（自動判斷 UTF-8／Big5 編碼、5 秒逾時），統計關鍵字次數 |
| 1 | Page Ranking | `WebPage`：加權計分（標題 ×3、h1~h3 ×2）+ 對數長度正規化；`VisibleTextExtractor` 用堆疊解析 HTML，只取看得到的文字 |
| 2 | Site Ranking | `WebNode` / `WebTree`：同網域相關子頁爬取、樹狀結構、整站分數 = 首頁分數 + 0.3 × 最佳子頁分數 |
| 3 | Refine the rank of Google | `TavilySearchService`：以關鍵字取得候選網站與摘要（原 `Google.java` 改用 Tavily API），再套用 Stage 2 重新排名 |
| 4 | Semantics Analysis | `SearchEngineService`：以文件頻率（出現在幾個網站）萃取中英文相關詞，擴充關鍵字並迭代第二輪搜尋 |
| 5 | Publish Online / App | Spring Boot 後端（`/api/search`）+ `static/index.html` 搜尋頁，附 `Dockerfile`；網站樹狀圖視覺化尚未完成（見「後續規劃」） |
| 6 | Compare with LLM | 規劃中：與 ChatGPT / Gemini 的回答比較（做法見下方「Stage 6：與 LLM 比較」） |