# 演唱會搜尋引擎（DS Group 1）

> 資料結構課程小組專案 — *Let's Beat Google!*
> 針對「演唱會資訊」的垂直領域搜尋引擎：先向 Tavily 取得候選網站，再用自訂的整站樹狀計分重新排序，把真正有內容的售票、場館與活動資訊站排到前面，並從多個網站交叉比對出演唱會的日期與地點。

## 專案簡介

一般搜尋引擎搜尋「歌手名 + 演唱會」時，前幾名常是內容空洞的新聞短訊、過期場次、多位藝人的總整理文章或轉載文章。本專案把搜尋 API 當成「海選」，再用針對演唱會領域設計的權重，整站爬取、建樹、計分、重新排名。

## 快速開始

### 需求
- JDK 21
- Maven（或使用專案內的 `mvnw` / `mvnw.cmd`）
- 一組 [Tavily](https://tavily.com) API key（有免費額度）

### 設定 API key（金鑰不要推上 GitHub）

方法 A：環境變數（建議）

```powershell
# Windows PowerShell
$env:TAVILY_API_KEY="你的key"
```

```bash
# macOS / Linux
export TAVILY_API_KEY="你的key"
```

方法 B：secret 設定檔
複製 `demo/src/main/resources/application-secret.properties.example` 為同資料夾的 `application-secret.properties`，填入金鑰。此檔已被 `.gitignore` 排除。

### 執行

```bash
cd demo
./mvnw spring-boot:run        # Windows：mvnw.cmd spring-boot:run
```

開啟瀏覽器 http://localhost:8080 ，輸入藝人名稱（可另外輸入地點）即可搜尋。

### API

```
GET /api/search?query=<藝人>&location=<地點，可省略>
```

回傳依分數由高到低排序的網站列表，每筆包含 `title`、`url`、`score`，以及從網頁文字擷取出的場次 `shows`（日期＋地點）。

### Docker

```bash
cd demo
docker build -t ds-group1 .
docker run -p 8080:8080 -e TAVILY_API_KEY=你的key ds-group1
```

## 運作流程

1. 使用者輸入藝人名稱（與可選的地點）。
2. 呼叫 Tavily 取得候選網站（標題、網址、內容摘要）。
3. 每個候選網站建立 `WebTree`（根＋一層子頁）：最多 3 個相關子頁，以 `HashSet` 避免重複造訪，只追同網域的連結。
4. 計算單頁分數與整站分數（見下）。
5. 過濾與扣分：標題未提到藝人、綜合整理網站（懶人包、行事曆、列表頁等）會被排除或打折。
6. **Stage 4**：從前幾名網站萃取高頻相關詞，加入關鍵字表並擴充搜尋，做第二輪搜尋，兩輪結果以網址去重後重新計分、排序。
7. 從網頁文字擷取場次日期與地點（`ShowSchedule`），一併回傳。

## 計分方式

**單頁分數**

```
Page Score(w) = ( Σ k.weight × count(k, w) ) ÷ log10(L)     （L ≥ 10；L < 10 時不除）
```

`count(k, w)` 為關鍵字 k 在網頁 w 中不分大小寫的出現次數，`L` 為頁面長度。除以長度的對數，是為了避免長網頁、也避免極短貼文分數失真。

**整站分數（目前實作，`WebTree.getFinalSiteScore`）**

```
Site Score = ( 首頁分數 + 0.3 × 最佳子頁的節點分數 ) × 扣分倍率
```

- 子頁只收「同網域」且連結文字含加分關鍵字的連結，最多 3 個。
- 取「最佳子頁」而不是全部加總或平均，目的是讓資訊完整的站（子頁也有高分）勝出，同時不被大量無關子頁稀釋或墊高。
- 扣分倍率：1 = 正常，0.2 / 0.3 = 疑似多藝人綜合整理網站，0 = 排除。

> Proposal 原本的設計是 `N(v) = Page Score(v) + 0.5 × Σ N(child)`、`Site Score = N(root) ÷ 節點總數`（節點分數仍保留在 `WebNode`，用於子頁分數）。實作後改為上式，原因見下方差異表。

**關鍵字權重（目前實作）**

| 類別 | 權重 | 例子 |
|---|---|---|
| 使用者輸入的藝人 / 地點 | +100 / +50（只看有沒有出現：內文、標題各算一次，不按次數累加） | 使用者輸入 |
| 票務與演出細節 | +50 | 售票時間、開賣、票價、座位圖、場次 |
| 售票平台 | +40 | 拓元、KKTIX、寬宏、年代售票 |
| 場館 | +30 | 臺北小巨蛋、高雄巨蛋、arena |
| 活動類型 | +10 | 演唱會、巡迴、見面會、tour |
| 明年 | +30 | 依今天日期自動計算（今天 2026/12 → 2027） |
| 今年 | +10 / 0 / −10 | 上半年 / 7–9 月 / 10 月以後（年底時今年場次多已結束） |
| 往年（10 年內） | −60 | 自動計算（2016 ~ 2025） |
| 今年已過的月份 / 演出結束 | −20 / −40 | 例如今天 12 月：2026年1月 ~ 11月 |
| 次相關 | −20 | 專輯、歌詞、新歌 |
| 不相關 | −100 | 訂房、飯店、緋聞、八卦 |

**場次時效倍率**：用 `ShowSchedule` 擷取頁面上的演出日期，有未來場次 ×1.5，場次全部已結束 ×0.2。擷取不到日期時，改比較「明年」與「往年」年份的出現次數：往年明顯較多視為過季（×0.2），明年較多視為未來場次（×1.5）。

> 時效用「倍率」而不是加減分：加減分會被大量加分詞淹沒（例如過期扣 −60 只影響總分約 10%），倍率則不受總分大小影響。

**官方售票頁**：另外只在官方售票平台網域內補搜一次。

最終排序的保留條件：
- 頁面提到藝人：英數字藝人名要「整個字」符合（IVE 不會因為 LIVE 而符合），中文允許忽略空白。
- 有輸入地點時，頁面必須提到該地點，包含別名（首爾 / Seoul / 서울、台北 / 臺北 / Taipei）。
- 分數 ≥ 第一名的 10%（相對門檻）。
- 例外：官方售票平台上、**標題就是這位藝人**的活動頁，只要分數 > 0 就保留，未結束的排最前面。

## 專案結構

```
demo/src/main/java/com/example/demo/
├── DemoApplication.java
├── controller/SearchController.java      # /api/search
├── service/
│   ├── TavilySearchService.java          # 呼叫 Tavily 取得候選網站
│   └── SearchEngineService.java          # 兩輪搜尋、過濾、排序、Stage 4 萃取
└── model/
    ├── WebTree.java / WebNode.java       # 網站樹與節點分數
    ├── WebPage.java / WordCounter.java   # 單頁計分、關鍵字計數
    ├── VisibleTextExtractor.java         # 取出可見文字
    ├── ShowSchedule.java                 # 擷取場次（日期＋地點）
    └── Keywords.java                     # 關鍵字與權重
demo/src/main/resources/static/index.html # 前端搜尋頁
```

## 與 Proposal 的差異

| 項目 | Proposal | 目前實作 | 原因 |
|---|---|---|---|
| 候選網站來源 | 直接取得 Google 結果 | Tavily API | Google 結果常抓不到內容（只回傳 “Google Search”） |
| 整站分數 | 節點分數加總（子節點 × 0.5）÷ 節點總數 | 首頁分數 + 0.3 × 最佳子頁分數，再乘扣分倍率 | 平均會稀釋好站、也不足以排除多藝人整理文 |
| 權重 | 10 / 5 / 1 三級 | 更細的多級權重與負權重 | 排除過期、不相關內容 |
| 綜合網站處理 | 只靠平均分數 | 標題／網址／內文比例的過濾與扣分 | 見上 |
| 額外功能 | — | Stage 4 相關詞萃取、場次擷取、網站介面 | — |

## 已知限制

- 售票網站（拓元、KKTIX 等）有反爬蟲，無法直接爬取，改用 Tavily 提供的內容摘要評分。
- 只追同網域的子頁，避免爬到社群平台等外部連結。
- 搜尋品質依賴 Tavily 的候選網站與免費額度（約 100 RPM）。

## 成員

資料結構課程 上午班 第一組
