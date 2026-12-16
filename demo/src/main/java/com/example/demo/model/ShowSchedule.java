package com.example.demo.model;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 從網頁文字中找出所有場次：每一場的「演出日期」和「演出地點」
public class ShowSchedule {

    // 一場演出
    public static class Show {
        public final LocalDate date;
        public final String place; // 找不到地點時為 ""

        Show(LocalDate date, String place) {
            this.date = date;
            this.place = place;
        }
    }

    // 2026/12/20、2026-12-20、2026.12.20、2026年12月20日
    private static final Pattern FULL_DATE =
            Pattern.compile("(20\\d{2})\\s*[年/.\\-]\\s*(\\d{1,2})\\s*[月/.\\-]\\s*(\\d{1,2})");
    // 美式日期 MM/DD/YY、MM/DD/YYYY：12/15/26、12-15-2026、1.9.27（三段要用同一種符號）
    // 第一段大於 12（例如 15/12/26）代表是歐式 DD/MM/YY，會自動對調
    private static final Pattern US_DATE = Pattern.compile(
            "(?<![\\d/.\\-])(\\d{1,2})([/.\\-])(\\d{1,2})\\2(20\\d{2}|\\d{2})(?![\\d/.\\-])");
    // 12月20日（沒寫年份）；「12月12、13日」這種後面接著下一天的，第一天可以沒有「日」
    private static final Pattern MONTH_DAY = Pattern.compile(
            "(?<![\\d年/.\\-])(\\d{1,2})\\s*月\\s*(\\d{1,2})(?:\\s*[日號]|(?=\\s*(?:[、,，&~～〜\\-–—]|和|與|及|跟|至|到)\\s*\\d))");

    // 同一個月連續寫好幾天：「12、13日」「12日與13日」「12-14日」「Dec 12 & 13」「Dec 12-13」
    // 每次往後抓一天：分隔符號 + 日（後面不能接「月、/、:」，那是另一個完整日期或時間）
    private static final Pattern NEXT_DAY = Pattern.compile(
            "(?:\\s*[日號])?\\s*([、,，&~～〜\\-–—]|以及|和|與|及|跟|至|到|and|to)\\s*(\\d{1,2})(?:st|nd|rd|th)?(?!\\d)"
            + "(?!\\s*[月/.:：\\-]\\s*\\d)(?:\\s*[日號]|(?![\\p{IsHan}a-z]))");
    // 這些分隔符號代表「範圍」：12-14日 = 12、13、14 日
    private static final Pattern RANGE_SEP = Pattern.compile("[~～〜\\-–—]|至|到|to");
    // 兩個日期中間只有分隔符號（「3月12日、3月13日」）
    private static final Pattern JUST_SEP = Pattern.compile(
            "\\s*[日號]?\\s*(?:\\(.{1,3}\\)|（.{1,3}）)?\\s*([、,，&~～〜\\-–—/]|以及|和|與|及|跟|至|到|and|to)?\\s*");
    // 「Dec 12-13, 2027」：連續日期後面才寫年份
    private static final Pattern YEAR_AFTER = Pattern.compile("^,?\\s*(20\\d{2})(?!\\d)");

    // 英文日期：Feb 14, 2027／February 14／Sat, Feb 14／Dec152026（月份在前，中間可以沒有空格）
    private static final Pattern EN_MONTH_DAY = Pattern.compile(
            "\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?\\s*(\\d{1,2})(?:st|nd|rd|th)?(?:,?\\s*(20\\d{2}))?(?!\\d)");
    // 英文日期：14 March 2027／14 Feb／15Dec2026（日在前，中間可以沒有空格）
    private static final Pattern EN_DAY_MONTH = Pattern.compile(
            "\\b(\\d{1,2})(?:st|nd|rd|th)?\\s*(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?(?:,?\\s*(20\\d{2}))?(?!\\d)");
    private static final String MONTHS = "janfebmaraprmayjunjulaugsepoctnovdec";
    
    // 英文的售票說法
    private static final String EN_SALE_WORDS = "|presale|pre-sale|on sale|onsale|ticket sale|general sale";

    // 日期前面出現這些字：開賣日、發文日、生日、發行日…，不是演出日
    private static final Pattern NOT_SHOW_BEFORE = Pattern.compile(
            "全面|中午|上午|開賣|售票|優先|訂票|預售|發售|預購|購票|搶票|登記|抽選|開搶|發布|發佈|更新|出版|刊登|上架|截止|公告|記者|出生|生日|出道|發行|上映|播出|退票|會員|membership"
            + EN_SALE_WORDS);
    // 日期後面緊接著這些字 也不是演出日
    private static final Pattern NOT_SHOW_AFTER = Pattern.compile(
            "起|全面|接續|中午|上午|開賣|優先|率先|起售|發售|推出|開搶|開放購票|售票|截止|為止|之前|報導|日電|發行|出版|首波|上映|播出|出生|生日|出道|公布|宣布|更新|退票|抽選|登記|membership"
            + EN_SALE_WORDS);

    // 加分線索：日期附近有這些，才比較像真的演出日期
    private static final Pattern SHOW_WORDS = Pattern.compile(
            "演出|開唱|公演|場次|演唱會|巡演|巡迴|登場|舉行|舉辦|開演|入場|show|live|concert|tour|tickets|doors|venue");
    private static final Pattern WEEKDAY = Pattern.compile(
            "[（(]\\s*[一二三四五六日天]\\s*[）)]|週[一二三四五六日]|星期[一二三四五六日天]|\\b(mon|tue|wed|thu|fri|sat|sun)");
    private static final Pattern SHOW_TIME = Pattern.compile("\\d{1,2}\\s*[:：]\\s*\\d{2}|晚上|下午|\\bpm\\b");
    // 地點名稱裡有這些字，就當成場館
    private static final Pattern VENUE_HINT = Pattern.compile(
            "巨蛋|體育|中心|球場|展覽館|館|zepp|legacy|dome|arena|stadium|hall|garden|center|centre|theatre|theater|amphitheater|pavilion|the o2");

    private static final int MIN_SCORE = 3;       // 線索分數至少要這麼多才算演出日期
    private static final int MAX_CANDIDATES = 100; // 一頁超過這麼多場通常都是行事曆或總整理 整頁不列

    // 地點：場館優先 沒有的話才用城市
    private static final Map<String, String> PLACES = new LinkedHashMap<>();
    static {
        String[][] pairs = {
            // 場館
            {"台北小巨蛋", "臺北小巨蛋"}, {"臺北小巨蛋", "臺北小巨蛋"}, {"台北大巨蛋", "臺北大巨蛋"}, {"臺北大巨蛋", "臺北大巨蛋"},
            {"台北流行音樂中心", "臺北流行音樂中心"}, {"臺北流行音樂中心", "臺北流行音樂中心"}, {"南港展覽館", "南港展覽館"},
            {"林口體育館", "林口體育館"}, {"新莊體育館", "新莊體育館"}, {" Legacy TERA", "Legacy TERA"},
            {"Legacy Taichung", "Legacy Taichung"},{"ZEPP New Taipei", "ZEPP New Taipei"}, {"桃園國際棒球場", "桃園國際棒球場"}, {"台中洲際棒球場", "臺中洲際棒球場"},
            {"高雄巨蛋", "高雄巨蛋"}, {"Kaohsiung Arena", "高雄巨蛋"}, {"高雄國家體育場", "高雄國家體育場"}, {"高雄世運主場館", "高雄國家體育場"},
            {"高雄流行音樂中心", "高雄流行音樂中心"}, {"LIVE WAREHOUSE", "LIVE WAREHOUSE"}, {"Tokyo Dome", "東京巨蛋"},
            {"KSPO DOME", "KSPO DOME"}, {"Gocheok Sky Dome", "高尺天空巨蛋"}, {"INSPIRE ARENA", "INSPIRE ARENA"},

            // 城市
            {"台北", "台北"}, {"臺北", "台北"}, {"新北", "新北"}, {"桃園", "桃園"}, {"新竹", "新竹"},
            {"台中", "台中"}, {"臺中", "台中"}, {"嘉義", "嘉義"}, {"台南", "台南"}, {"臺南", "台南"},
            {"高雄", "高雄"}, {"首爾", "首爾"}, {"東京", "東京"}, {"大阪", "大阪"}, {"名古屋", "名古屋"}, {"福岡", "福岡"},
            {"香港", "香港"}, {"澳門", "澳門"}, {"新加坡", "新加坡"}, {"曼谷", "曼谷"}, {"吉隆坡", "吉隆坡"},
            {"上海", "上海"}, {"北京", "北京"},

            // 城市英文
            {"Taipei", "台北"}, {"New Taipei", "新北"}, {"Taoyuan", "桃園"}, {"Hsinchu", "新竹"},
            {"Taichung", "台中"}, {"Tainan", "台南"}, {"Kaohsiung", "高雄"}, {"Seoul", "首爾"}, {"Busan", "釜山"},
            {"Tokyo", "東京"}, {"Osaka", "大阪"}, {"Nagoya", "名古屋"}, {"Fukuoka", "福岡"},
            {"Hong Kong", "香港"}, {"Macau", "澳門"}, {"Macao", "澳門"}, {"Singapore", "新加坡"}, {"Bangkok", "曼谷"},
            {"Kuala Lumpur", "吉隆坡"}, {"Manila", "馬尼拉"}, {"Jakarta", "雅加達"}, {"Hanoi", "河內"}, {"Ho Chi Minh City", "胡志明市"},
            {"Shanghai", "上海"}, {"Beijing", "北京"}, { "Guangzhou", "廣州"}, {"Shenzhen", "深圳"}, {"Chengdu", "成都"},
            {"Xi'an", "西安"}, {"Hangzhou", "杭州"},
            // 美國
            {"New York", "紐約"}, {"Los Angeles", "洛杉磯"}, {"Las Vegas", "拉斯維加斯"}, {"Chicago", "芝加哥"},
            {"San Francisco", "舊金山"}, {"Boston", "波士頓"}, {"Seattle", "西雅圖"}, {"Atlanta", "亞特蘭大"},
            {"Houston", "休士頓"}, {"Dallas", "達拉斯"}, {"Miami", "邁阿密"}, {"Philadelphia", "費城"},
            {"Nashville", "納許維爾"}, {"Minneapolis", "明尼亞波利斯"}, {"Washington", "華盛頓特區"},
            {"Denver", "丹佛"}, {"Phoenix", "鳳凰城"}, { "Orlando", "奧蘭多"}, {"Portland", "波特蘭"},
            {"San Diego", "聖地牙哥"}, {"Detroit", "底特律"}, {"Baltimore", "巴爾的摩"}, {"New Orleans", "新奧爾良"},
            {"Salt Lake City", "鹽湖城"}, {"Inglewood", "英格爾伍德"}, {"Brooklyn", "布魯克林"}, {"Santa Clara", "聖塔克拉拉"},
            {"San Jose", "聖荷西"}, {"Santa Ana", "聖安娜"}, {"Anaheim", "安納罕"},
            {"Sacramento", "沙加緬度"}, {"Oakland", "奧克蘭"}, {"St. Louis", "聖路易斯"}, {"Cleveland", "克里夫蘭"},
            {"Pittsburgh", "匹茲堡"}, {"Columbus", "哥倫布"}, {"Indianapolis", "印第安納波利斯"}, {"Arlington", "阿靈頓"}, {"Tampa", "坦帕"}, {"Charlotte", "夏洛特"}, {"Cincinnati", "辛辛那提"},
            {"Kansas", "堪薩斯市"}, {"Milwaukee", "密爾瓦基"}, {"Raleigh", "羅利"}, {"Virginia Beach", "維吉尼亞海灘"},
            {"Oklahoma", "奧克拉荷馬市"}, {"Louisville", "路易斯維爾"}, {"Memphis", "孟菲斯"}, {"Richmond", "里士滿"},
            {"Buffalo", "布法羅"}, {"Newark", "紐瓦克"}, {"Orlando", "奧蘭多"}, {"Providence", "普羅維登斯"}, {"Honolulu", "檀香山"}, {"Birmingham", "伯明翰"}, {"Rochester", "羅徹斯特"}, {"Des Moines", "得梅因"}, {"Madison", "麥迪遜"},
            {"Fresno", "弗雷斯諾"}, {"Spokane", "斯波坎"}, {"Boise", "博伊西"}, {"Wichita", "威奇托"}, {"Tulsa", "塔爾薩"},
            {"Colorado Springs", "科羅拉多泉"}, {"Omaha", "奧馬哈"}, {"Albuquerque", "阿爾伯克基"}, {"Tucson", "圖森"},
            {"Fayetteville", "費耶特維爾"}, {"Anchorage", "安克雷奇"}, {"Baton Rouge", "巴吞魯日"}, {"East Rutherford", "東拉瑟福德"},
            {"Hartford", "哈特福德"}, {"Little Rock", "小石城"}, {"Wilmington", "威明頓"}, {"Augusta", "奧古斯塔"}, {"Bakersfield", "貝克斯菲爾德"},
            // 加拿大
            {"Toronto", "多倫多"}, {"Vancouver", "溫哥華"}, {"Montreal", "蒙特婁"},
            {"Calgary", "卡加利"}, {"Ottawa", "渥太華"}, {"Edmonton", "埃德蒙頓"},
            {"Oakland", "奧克蘭"}, {"Winnipeg", "溫尼伯"}, {"Quebec", "魁北克"},
            // 歐洲
            {"London", "倫敦"}, {"Cardiff", "卡迪夫"}, {"Manchester", "曼徹斯特"}, {"Dublin", "都柏林"}, {"Edinburgh", "愛丁堡"}, {"Paris", "巴黎"},
            {"Berlin", "柏林"}, {"Munich", "慕尼黑"}, {"Hamburg", "漢堡"}, {"Amsterdam", "阿姆斯特丹"}, {"Brussels", "布魯塞爾"},
            {"Madrid", "馬德里"}, {"Barcelona", "巴塞隆納"}, {"Lisbon", "里斯本"}, {"Milan", "米蘭"},
            {"Rome", "羅馬"}, {"Vienna", "維也納"}, {"Zurich", "蘇黎世"}, {"Prague", "布拉格"},
            {"Warsaw", "華沙"}, {"Stockholm", "斯德哥爾摩"}, {"Copenhagen", "哥本哈根"},
            { "Oslo", "奧斯陸"}, {"Helsinki", "赫爾辛基"}, {"Reykjavik", "雷克雅維克"},
            {"Budapest", "布達佩斯"}, {"Athens", "雅典"}, {"Istanbul", "伊斯坦堡"},
            // 南美
            {"São Paulo", "聖保羅"}, {"Sao Paulo", "聖保羅"}, {"Rio de Janeiro", "里約熱內盧"},
            { "Buenos Aires", "布宜諾斯艾利斯"}, {"Santiago", "聖地牙哥"}, {"Lima", "利馬"},
            {"Bogotá", "波哥大"}, {"Bogota", "波哥大"}, {"Caracas", "加拉加斯"},
            //大洋洲
            {"Sydney", "雪梨"}, {"Melbourne", "墨爾本"}, {"Auckland", "奧克蘭"}, {"Brisbane", "布里斯本"},
            { "Perth", "珀斯"}, {"Wellington", "威靈頓"}, {"Adelaide", "阿德萊德"}, {"Christchurch", "基督城"},

            //城市韓文
            {"서울", "首爾"}, {"부산", "釜山"}, {"대구", "大邱"}, {"인천", "仁川"}, {"광주", "光州"},
            {"대전", "大田"}, {"울산", "蔚山"}, {"수원", "水原"}, {"창원", "昌原"}, {"성남", "城南"},
            {"고양", "高陽"}, {"용인", "龍仁"}, {"청주", "淸州"}, {"전주", "全州"}, {"천안", "天安"},
            {"포항", "浦項"}, {"제주", "濟州"}
        };
        for (String[] p : pairs) {
            PLACES.put(p[0].toLowerCase(), p[1]);
        }
    }

        // 國家：場館和城市都找不到時才用
    private static final Map<String, String> COUNTRIES = new LinkedHashMap<>();
    static {
        String[][] pairs = {
            // 亞洲
            {"台灣", "台灣"}, {"臺灣", "台灣"}, {"Taiwan", "台灣"},
            {"韓國", "韓國"}, {"南韓", "韓國"}, {"Korea", "韓國"},
            {"日本", "日本"}, {"Japan", "日本"},
            {"中國", "中國"}, {"China", "中國"},
            {"泰國", "泰國"}, {"Thailand", "泰國"},
            {"馬來西亞", "馬來西亞"}, {"Malaysia", "馬來西亞"},
            {"菲律賓", "菲律賓"}, {"Philippines", "菲律賓"},
            {"新加坡", "新加坡"}, {"Singapore", "新加坡"},
            {"印尼", "印尼"}, {"Indonesia", "印尼"},
            {"越南", "越南"}, {"Vietnam", "越南"},
            {"印度", "印度"}, {"India", "印度"},
            {"阿聯酋", "阿聯酋"}, {"United Arab Emirates", "阿聯酋"},
            // 北美
            {"美國", "美國"}, {"United States", "美國"},
            {"加拿大", "加拿大"}, {"Canada", "加拿大"},
            // 歐洲
            {"英國", "英國"}, {"United Kingdom", "英國"}, {"England", "英國"},
            {"愛爾蘭", "愛爾蘭"}, {"Ireland", "愛爾蘭"},
            {"法國", "法國"}, {"France", "法國"},
            {"德國", "德國"}, {"Germany", "德國"},
            {"荷蘭", "荷蘭"}, {"Netherlands", "荷蘭"},
            {"比利時", "比利時"}, {"Belgium", "比利時"},
            {"西班牙", "西班牙"}, {"Spain", "西班牙"},
            {"葡萄牙", "葡萄牙"}, {"Portugal", "葡萄牙"},
            {"義大利", "義大利"}, {"Italy", "義大利"},
            {"奧地利", "奧地利"}, {"Austria", "奧地利"},
            {"瑞士", "瑞士"}, {"Switzerland", "瑞士"},
            {"捷克", "捷克"}, {"Czech", "捷克"},
            {"波蘭", "波蘭"}, {"Poland", "波蘭"},
            {"瑞典", "瑞典"}, {"Sweden", "瑞典"},
            {"丹麥", "丹麥"}, {"Denmark", "丹麥"},
            // 南美
            {"巴西", "巴西"}, {"Brazil", "巴西"},
            // 大洋洲
            {"澳洲", "澳洲"}, {"澳大利亞", "澳洲"}, {"Australia", "澳洲"},
            {"紐西蘭", "紐西蘭"}, {"New Zealand", "紐西蘭"}
        };
        for (String[] p : pairs) {
            COUNTRIES.put(p[0].toLowerCase(), p[1]);
        }
    }

    // 沒寫年份的日期，最多只推算到今天之後幾個月（12 月時 = 明年 8 月中以前；8 月以後的算今年）
    private static final int MAX_MONTHS_AHEAD = 8;

    private static final int MAX_SHOWS = 100; // 每個網站最多列幾場

    // 這個詞是不是地名，或包含地名（場館、城市、國家，中英文都算），給 Stage 4 萃取關鍵字時排除用
    //   中文：「台北小巨蛋」「台北場」「北小巨」這種包含地名、或是地名一部分的詞都算
    //   英文：要整個單字相同才算（避免「rome」把「romeo」也排除）
    // 地點的所有寫法：輸入「首爾」-> 首爾、seoul、서울；輸入「台北」-> 台北、臺北、taipei…
    public static java.util.Set<String> placeAliases(String loc) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        if (loc == null || loc.trim().isEmpty()) return out;
        String l = loc.trim().toLowerCase();
        out.add(l);
        String canonical = PLACES.getOrDefault(l, loc.trim());
        out.add(canonical.toLowerCase());
        for (Map.Entry<String, String> e : PLACES.entrySet()) {
            if (e.getValue().equals(canonical)) out.add(e.getKey());
        }
        return out;
    }

    public static boolean containsPlace(String term) {
        String t = term.toLowerCase().trim();
        if (t.length() < 2) return false;
        for (Map<String, String> dict : List.of(PLACES, COUNTRIES)) {
            for (Map.Entry<String, String> e : dict.entrySet()) {
                for (String name : new String[] { e.getKey(), e.getValue().toLowerCase() }) {
                    if (name.matches("[a-z0-9 .'&-]+")) {
                        if ((" " + t + " ").contains(" " + name + " ") || (" " + name + " ").contains(" " + t + " ")) return true;
                    } else if (t.contains(name) || name.contains(t)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static List<Show> extract(String text) {
        String all = text == null ? "" : text;
        String lower = all.toLowerCase();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Taipei"));

        // 先找出所有日期（含開賣日），依照在文字中的位置排序
        List<int[]> hits = new ArrayList<>(); // {位置, 年(沒寫為 0), 月, 日}
        Matcher m = FULL_DATE.matcher(all);
        while (m.find()) {
            hits.add(new int[] { m.start(), Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), m.end() });        }
        m = US_DATE.matcher(all);
        while (m.find()) {
            int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(3));
            int year = m.group(4).length() == 2 ? 2000 + Integer.parseInt(m.group(4)) : Integer.parseInt(m.group(4));
            int month = a, day = b;
            if (a > 12 && b <= 12) { month = b; day = a; }   // 15/12/26 -> 12 月 15 日
            hits.add(new int[] { m.start(), year, month, day, m.end() });
        }
        m = MONTH_DAY.matcher(all);
        while (m.find()) {
            hits.add(new int[] { m.start(), 0, Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), m.end() });        }
        m = EN_MONTH_DAY.matcher(lower);
        while (m.find()) {
            int year = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
            hits.add(new int[] { m.start(), year, MONTHS.indexOf(m.group(1)) / 3 + 1, Integer.parseInt(m.group(2)), m.end() });
        }
        m = EN_DAY_MONTH.matcher(lower);
        while (m.find()) {
            int year = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
            hits.add(new int[] { m.start(), year, MONTHS.indexOf(m.group(2)) / 3 + 1, Integer.parseInt(m.group(1)), m.end() });
        }
        hits.sort((x, y) -> Integer.compare(x[0], y[0]));

        // 不同格式可能抓到同一段文字（例如「14 Feb 2027」），重疊的只留第一個
        List<int[]> noOverlap = new ArrayList<>();
        for (int[] h : hits) {
            if (noOverlap.isEmpty() || h[0] >= noOverlap.get(noOverlap.size() - 1)[4]) noOverlap.add(h);
        }
        hits = noOverlap;

        // 「12、13日」「Dec 12-14」：把同一個月接著寫的日子也加進來，和第一天共用同一段文字
        //（共用同一個地點、同樣的分數，才不會因為第二天沒寫地點而被刪掉）
        List<List<Integer>> sameMonthDays = new ArrayList<>();
        for (int i = 0; i < hits.size(); i++) {
            int[] h = hits.get(i);
            int limit = i + 1 < hits.size() ? hits.get(i + 1)[0] : all.length();
            List<Integer> days = new ArrayList<>();
            days.add(h[3]);
            Matcher nx = NEXT_DAY.matcher(lower).region(h[4], limit);
            while (nx.lookingAt()) {
                int prev = days.get(days.size() - 1), day = Integer.parseInt(nx.group(2));
                if (day <= prev || day - h[3] > 7) break;          // 只接受往後 7 天內（避免把「3位」「20歲」當成日期）
                if (RANGE_SEP.matcher(nx.group(1)).matches()) {
                    for (int dd = prev + 1; dd <= day; dd++) days.add(dd);   // 12-14 -> 13、14
                } else {
                    days.add(day);
                }
                h[4] = nx.end();
                nx.region(h[4], limit);
            }
            Matcher ya = YEAR_AFTER.matcher(lower.substring(h[4], Math.min(limit, h[4] + 8)));
            if (h[1] == 0 && days.size() > 1 && ya.find()) {
                h[1] = Integer.parseInt(ya.group(1));
                h[4] += ya.end();
            }
            sameMonthDays.add(days);
        }

        // 往後找地點的範圍：到下一個日期為止。但「3月12日、3月13日 臺北小巨蛋」這種
        // 兩個日期中間只有「、和與」的，地點寫在最後面，所以範圍延伸到下一組日期為止
        int[] win = new int[hits.size()];
        for (int i = hits.size() - 1; i >= 0; i--) {
            if (i + 1 >= hits.size()) { win[i] = all.length(); continue; }
            String between = lower.substring(hits.get(i)[4], hits.get(i + 1)[0]);
            win[i] = JUST_SEP.matcher(between).matches() ? win[i + 1] : hits.get(i + 1)[0];
        }

        List<LocalDate> dates = new ArrayList<>();
        List<Integer> positions = new ArrayList<>();
        List<Integer> dateEnds = new ArrayList<>(); 
        List<Integer> windowEnds = new ArrayList<>(); // 往後找地點時，最多找到下一個日期之前
        int pageYear = pageYear(all, today);   // 整個網頁最常出現的年份
        LocalDate last = null;   // 前一個日期，用來推算「1月3日」這種沒寫年份的日期是哪一年
        int lastPos = -1;        // 前一個日期在文字中的位置
        for (int i = 0; i < hits.size(); i++) {
            int[] h = hits.get(i);
            LocalDate d;
            if (h[1] != 0) {
                d = toDate(h[1], h[2], h[3]);
            } else {
                d = guessYear(all, h[0], h[2], h[3], last, lastPos, pageYear, today);
                d = matchWeekday(d, weekdayNear(lower, h[0], h[4]), today);
                // 推算出來的日期離今天超過 MAX_MONTHS_AHEAD 個月 -> 那麼久以後的場次通常還沒公布，改回前一年
                if (d != null && d.isAfter(today.plusMonths(MAX_MONTHS_AHEAD))) d = d.minusYears(1);
            }
            if (d == null) continue;
            last = d;
            lastPos = h[0];
            // 第一天和接著寫的每一天（「12、13日」的 13 日），用同一段文字判斷
            for (int day : sameMonthDays.get(i)) {
                LocalDate dd = toDate(d.getYear(), d.getMonthValue(), day);
                if (dd == null) continue;
                dates.add(dd);
                positions.add(h[0]);
                dateEnds.add(h[4]);
                windowEnds.add(win[i]);
            }
        }

        // 每個日期配上離它最近的地點，同一天同一個地點只留一筆
        Map<String, Show> unique = new LinkedHashMap<>();
        for (int i = 0; i < dates.size(); i++) {
            LocalDate d = dates.get(i);
            // 只要一年前到兩年後之間的日期，排除版權年份或很久以前的新聞
            if (d.isBefore(today.minusYears(1)) || d.getYear() > today.getYear() + 1) continue;
            // 日期前後 NEAR_CHARS 個字內就出現「開賣、售票、截止…」-> 一定不是演出日（不管附近有沒有地點）
            if (saleWordRightNextTo(lower, positions.get(i), dateEnds.get(i))) continue;
            // 日期「後面」（到下一個日期之前）就有地點 -> 這是一筆「日期 + 場地」的場次，
            // 前面的售票字是上一筆或按鈕的文字，不算；後面沒有地點，前面又離售票字最近，才當成開賣日
            String afterText = lower.substring(dateEnds.get(i), Math.min(windowEnds.get(i), dateEnds.get(i) + 60));
            boolean placeAfter = firstPlaceIndex(afterText) >= 0 || VENUE_HINT.matcher(afterText).find();
            if (!placeAfter && isExcludedBefore(lower, positions.get(i))) continue;

            String place = findPlace(lower, positions.get(i), windowEnds.get(i));
            // 日期附近的線索不夠，就不當成演出日期
            if (showScore(lower, positions.get(i), dateEnds.get(i), windowEnds.get(i), place) < MIN_SCORE) continue;
            unique.putIfAbsent(d + "|" + place, new Show(d, place));
        }

        // 同一天如果已經有找到地點的那筆，就不要再列「沒有地點」的那筆
        Set<LocalDate> datesWithPlace = new LinkedHashSet<>();
        for (Show s : unique.values()) {
            if (!s.place.isEmpty()) datesWithPlace.add(s.date);
        }
        List<Show> shows = new ArrayList<>();
        for (Show s : unique.values()) {
            if (s.place.isEmpty() && datesWithPlace.contains(s.date)) continue;
            shows.add(s);
        }

        // 場次多到不合理多半是行事曆或很多藝人的總整理，整頁都不列，避免列出別人的場次
        if (shows.size() > MAX_CANDIDATES) {
            return new ArrayList<>();
        }
        shows.sort((a, b) -> a.date.compareTo(b.date));
        return shows.size() > MAX_SHOWS ? shows.subList(0, MAX_SHOWS) : shows;
    }

    // 找日期附近的地點：先找場館和城市，都找不到才找國家
    private static String findPlace(String lower, int pos, int nextDatePos) {
        String place = nearest(PLACES, lower, pos, nextDatePos);
        return place.isEmpty() ? nearest(COUNTRIES, lower, pos, nextDatePos) : place;
    }

    // 在 dict 裡找離日期最近的名稱：先找日期後面（到下一個日期為止，最多 60 字），找不到再找前面 40 字
    private static String nearest(Map<String, String> dict, String lower, int pos, int nextDatePos) {
        String after = lower.substring(pos, Math.min(nextDatePos, pos + 60));
        String bestAfter = "";
        int bestIdx = Integer.MAX_VALUE, bestLen = 0;
        for (Map.Entry<String, String> e : dict.entrySet()) {
            int idx = after.indexOf(e.getKey());
            // 位置越前面越好；同一個位置時取比較長的名稱（「臺北小巨蛋」優先於「臺北」）
            if (idx >= 0 && (idx < bestIdx || (idx == bestIdx && e.getKey().length() > bestLen))) {
                bestAfter = e.getValue(); bestIdx = idx; bestLen = e.getKey().length();
            }
        }
        if (!bestAfter.isEmpty()) return bestAfter;

        String before = lower.substring(Math.max(0, pos - 40), pos);
        String bestBefore = "";
        int bestEnd = -1;
        for (Map.Entry<String, String> e : dict.entrySet()) {
            int idx = before.lastIndexOf(e.getKey());
            if (idx < 0) continue;
            int end = idx + e.getKey().length(); // 越靠近日期越好；結尾相同時取比較長的名稱
            if (end > bestEnd || (end == bestEnd && e.getKey().length() > bestLen)) {
                bestBefore = e.getValue(); bestEnd = end; bestLen = e.getKey().length();
            }
        }
        return bestBefore;
    }

    // 日期前後幾個字內出現 NOT_SHOW_BEFORE / NOT_SHOW_AFTER 的字，通常不是演出日
    private static final int NEAR_CHARS = 3;

    // 「售票：12/25」「會員 12/25」：字的結尾離日期開頭 NEAR_CHARS 個字以內
    // 「12/25 中午12:00」「12月25日（五）開賣」：字的開頭離日期結尾 NEAR_CHARS 個字以內
    private static boolean saleWordRightNextTo(String lower, int pos, int end) {
        Matcher b = NOT_SHOW_BEFORE.matcher(lower.substring(Math.max(0, pos - 30), pos));
        while (b.find()) {
            if (b.regionEnd() - b.end() <= NEAR_CHARS) return true;
        }
        Matcher a = NOT_SHOW_AFTER.matcher(lower.substring(end, Math.min(lower.length(), end + NEAR_CHARS + 12)));
        return a.find() && a.start() <= NEAR_CHARS;
    }

    // 看日期前面 20 個字：離日期最近的是「售票、記者…」這類字，就不是演出日；
    // 「演出、場次、show…」這類字離日期更近，就還是演出日
    private static boolean isExcludedBefore(String lower, int pos) {
        String before = lower.substring(Math.max(0, pos - 20), pos);
        int lastBad = lastMatchEnd(NOT_SHOW_BEFORE, before);
        if (lastBad < 0) return false;
        return lastBad > lastMatchEnd(SHOW_WORDS, before);
    }

    // 最後一次出現的結束位置（越大代表越靠近日期），沒出現回傳 -1
    private static int lastMatchEnd(Pattern p, String text) {
        Matcher m = p.matcher(text);
        int end = -1;
        while (m.find()) end = m.end();
        return end;
    }

    // 文字中第一個出現的地點（場館或城市）的位置，沒有就回傳 -1
    private static int firstPlaceIndex(String lowerText) {
        int first = -1;
            for (Map<String, String> dict : List.of(PLACES, COUNTRIES)) {
                for (String key : dict.keySet()) {
                    int idx = lowerText.indexOf(key);
                    if (idx >= 0 && (first < 0 || idx < first)) first = idx;
            }
        }
        return first;
    }

    // 幫一個日期打分數：附近線索越多，越像真的演出日期。回傳 -1 代表一定不是
    //   場館 +3、城市 +2、演出時間（19:30）+2、星期（（六））+1、演出相關字 +2
    private static int showScore(String lower, int pos, int end, int nextDatePos, String place) {
        // 日期後面 12 個字內（到下一個日期為止）緊接著「開賣、報導…」，而且在出現地點之前 -> 不是演出日
        // （「2027/1/5 12:00 開賣」會排除；「2027/2/14 臺北小巨蛋 售票…」地點在前面，會保留）
        String near = lower.substring(end, Math.max(end, Math.min(nextDatePos, end + 12)));
        Matcher bad = NOT_SHOW_AFTER.matcher(near);
        if (bad.find()) {
            int placeIdx = firstPlaceIndex(near);
            if (placeIdx < 0 || bad.start() < placeIdx) return -1;
        }

        int score = 0;
        String rawAfter = lower.substring(end, Math.max(end, Math.min(nextDatePos, end + 40)));
        if (VENUE_HINT.matcher(rawAfter).find() && !VENUE_HINT.matcher(place.toLowerCase()).find()) {
            score += 1; // 日期後面有 Arena、Stadium、Hall 這類場館字，但清單裡沒有這個場館
        }
        if (COUNTRIES.containsValue(place)) {
            score += 1;                                       
        } else if (!place.isEmpty()) {
            score += VENUE_HINT.matcher(place.toLowerCase()).find() ? 3 : 2; // 場館 3、城市 2
        }
        String after = lower.substring(end, Math.max(end, Math.min(nextDatePos, end + 15)));
        if (SHOW_TIME.matcher(after).find()) score += 2;
        String justBefore = lower.substring(Math.max(0, pos - 6), pos); // 英文常把星期寫在前面：Sat, Feb 14
        if (WEEKDAY.matcher(after.substring(0, Math.min(after.length(), 6))).find()
                || WEEKDAY.matcher(justBefore).find()) score += 1;
        String before = lower.substring(Math.max(0, pos - 20), pos);
        if (SHOW_WORDS.matcher(before).find() || SHOW_WORDS.matcher(after).find()) score += 2;
        return score;
    }

    // 單獨寫出來的年份，例如「2026 巡迴演唱會」「2026年 演出場次」。不算：
    //   「2026年12月20日」完整日期裡的年份、「2026-2027」這種範圍（分不出是哪一年）、「© 2027」「Copyright 2027」版權年份
    private static final Pattern LONE_YEAR = Pattern.compile(
            "(?i)(?<!\\d)(?<![\\-~～至到]\\s{0,2})(?<!(?:©|copyright)\\s{0,2})(20\\d{2})(?!\\d)(?!\\s*[年/.\\-~～至到]\\s*\\d)");

    // 整個網頁最常出現的年份（只看去年、今年、明年），沒有就回傳 0
    private static int pageYear(String text, LocalDate today) {
        Map<Integer, Integer> count = new LinkedHashMap<>();
        for (Pattern p : List.of(LONE_YEAR, FULL_DATE)) {
            Matcher m = p.matcher(text);
            while (m.find()) {
                int y = Integer.parseInt(m.group(1));
                if (Math.abs(y - today.getYear()) <= 1) count.merge(y, 1, Integer::sum);
            }
        }
        int best = 0, bestCount = 0;
        for (Map.Entry<Integer, Integer> e : count.entrySet()) {
            int y = e.getKey(), c = e.getValue();
            // 次數一樣時選今年（例如 2026 和 2027 各出現 2 次）
            if (c > bestCount || (c == bestCount && y == today.getYear())) { best = y; bestCount = c; }
        }
        return best;
    }

    // 推算沒寫年份的日期（「9月20日」「Sep 20」）是哪一年，依序：
    //   1. 日期前面 100 字內有單獨寫出的年份，而且比前一個日期更靠近 -> 用那個年份
    //   2. 有前一個日期 -> 用它的年份；只有「12月 -> 1月」這種明顯跨年才 +1 年
    //   3. 整個網頁最常出現的年份（例如標題「aespa 2026 台北演唱會」）
    //   4. 都沒有 -> 選離今天最近的那一年（12 月看到「1月3日」是明年，看到「9月20日」是今年）
    private static LocalDate guessYear(String text, int pos, int month, int day,
                                       LocalDate last, int lastPos, int pageYear, LocalDate today) {
        Matcher y = LONE_YEAR.matcher(text.substring(Math.max(0, pos - 100), pos));
        int yearPos = -1, year = 0;
        while (y.find()) { yearPos = Math.max(0, pos - 100) + y.start(); year = Integer.parseInt(y.group(1)); }
        if (yearPos > lastPos) {
            return toDate(year, month, day);
        }

        if (last != null) {
            LocalDate d = toDate(last.getYear(), month, day);
            // 月份往回跳很多（例如 12月 -> 1月）才算跨年；只差一點點多半是網頁沒照順序寫
            if (d != null && last.getMonthValue() - month >= 6) d = d.plusYears(1);
            return d;
        }

        if (pageYear != 0) {
            return toDate(pageYear, month, day);
        }

        LocalDate best = null;
        for (int yr = today.getYear() - 1; yr <= today.getYear() + 1; yr++) {
            LocalDate d = toDate(yr, month, day);
            if (d == null) continue;
            if (best == null || Math.abs(d.toEpochDay() - today.toEpochDay()) < Math.abs(best.toEpochDay() - today.toEpochDay())) {
                best = d;
            }
        }
        return best;
    }

    // 日期旁邊寫的星期：「9月20日（日）」「9/20 週六」「Sat, Sep 20」「Sep 20 (Sat)」，回傳 1(一)~7(日)，沒有就回傳 0
    private static final Pattern WEEKDAY_AFTER = Pattern.compile(
            "^\\s*[日號]?\\s*[（(]?\\s*(?:週|周|星期|禮拜)?\\s*([一二三四五六日天])(?=\\s*[）)、,，\\s])"
            + "|^\\s*[日號]?\\s*(?:週|周|星期|禮拜)([一二三四五六日天])"
            + "|^\\s*,?\\s*[（(]?\\s*(mon|tue|wed|thu|fri|sat|sun)[a-z]*\\b");
    private static final Pattern WEEKDAY_BEFORE = Pattern.compile("\\b(mon|tue|wed|thu|fri|sat|sun)[a-z]*\\.?,?\\s*$");
    private static int weekdayNear(String lower, int pos, int end) {
        Matcher a = WEEKDAY_AFTER.matcher(lower.substring(end, Math.min(lower.length(), end + 8)));
        if (a.find()) {
            String w = a.group(1) != null ? a.group(1) : a.group(2) != null ? a.group(2) : a.group(3);
            return weekdayNumber(w);
        }
        Matcher b = WEEKDAY_BEFORE.matcher(lower.substring(Math.max(0, pos - 12), pos));
        return b.find() ? weekdayNumber(b.group(1)) : 0;
    }
    private static int weekdayNumber(String w) {
        int zh = "一二三四五六日".indexOf(w.equals("天") ? "日" : w);
        if (zh >= 0) return zh + 1;
        return List.of("mon", "tue", "wed", "thu", "fri", "sat", "sun").indexOf(w) + 1;
    }

    // 沒寫年份的日期旁邊有寫星期，就用星期來確認年份：
    // 例如「9月20日（日）」：2026/9/20 是星期日、2027/9/20 是星期一 -> 一定是 2026
    private static LocalDate matchWeekday(LocalDate d, int weekday, LocalDate today) {
        if (d == null || weekday == 0 || d.getDayOfWeek().getValue() == weekday) return d;
        for (int diff : new int[] { -1, 1 }) {
            LocalDate other = toDate(d.getYear() + diff, d.getMonthValue(), d.getDayOfMonth());
            if (other != null && other.getDayOfWeek().getValue() == weekday
                    && Math.abs(other.getYear() - today.getYear()) <= 1) {
                return other;
            }
        }
        return d;   // 前後一年都對不上，可能是星期寫錯，維持原本的推算
    }

    private static LocalDate toDate(int y, int mo, int d) {
        try {
            return LocalDate.of(y, mo, d);
        } catch (Exception e) {
            return null; // 無效日期，例如 2026/2/30
        }
    }
}