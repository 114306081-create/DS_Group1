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
    // 12月20日（沒寫年份）
    private static final Pattern MONTH_DAY =
            Pattern.compile("(?<![\\d年/.\\-])(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*[日號]");
    // 這些字代表是開賣日或發文日，不是演出日
    private static final Pattern NOT_SHOW_DATE =
            Pattern.compile("開賣|售票|預售|購票|搶票|登記|抽選|開搶|發布|發佈|更新|刊登|上架|截止");

    // 地點：場館優先 沒有的話才用城市
    private static final Map<String, String> PLACES = new LinkedHashMap<>();
    static {
        String[][] pairs = {
            // 場館
            {"台北小巨蛋", "臺北小巨蛋"}, {"臺北小巨蛋", "臺北小巨蛋"}, {"台北大巨蛋", "臺北大巨蛋"}, {"臺北大巨蛋", "臺北大巨蛋"},
            {"台北流行音樂中心", "臺北流行音樂中心"}, {"臺北流行音樂中心", "臺北流行音樂中心"}, {"南港展覽館", "南港展覽館"},
            {"林口體育館", "林口體育館"}, {"新莊體育館", "新莊體育館"}, {"Legacy Taipei", "Legacy Taipei"}, {"桃園國際棒球場", "桃園國際棒球場"}, {"台中洲際棒球場", "臺中洲際棒球場"},
            {"高雄巨蛋", "高雄巨蛋"}, {"高雄國家體育場", "高雄國家體育場"}, {"高雄世運主場館", "高雄國家體育場"},
            {"高雄流行音樂中心", "高雄流行音樂中心"}, {"Tokyo Dome", "東京巨蛋"},
            {"KSPO DOME", "KSPO DOME"}, {"Gocheok Sky Dome", "高尺天空巨蛋"}, {"INSPIRE ARENA", "INSPIRE ARENA"},

            // 城市
            {"台北", "台北"}, {"臺北", "台北"}, {"新北", "新北"}, {"桃園", "桃園"}, {"新竹", "新竹"},
            {"台中", "台中"}, {"臺中", "台中"}, {"台南", "台南"}, {"臺南", "台南"}, {"高雄", "高雄"},
            {"首爾", "首爾"}, {"東京", "東京"}, {"大阪", "大阪"}, {"名古屋", "名古屋"}, {"福岡", "福岡"},
            {"香港", "香港"}, {"澳門", "澳門"}, {"新加坡", "新加坡"}, {"曼谷", "曼谷"}, {"吉隆坡", "吉隆坡"},
            {"上海", "上海"}, {"北京", "北京"},

            // 城市英文
            {"Taipei", "台北"}, {"New Taipei", "新北"}, {"Taoyuan", "桃園"}, {"Hsinchu", "新竹"},
            {"Taichung", "台中"}, {"Tainan", "台南"}, {"Kaohsiung", "高雄"},
            {"Seoul", "首爾"}, {"Tokyo", "東京"}, {"Osaka", "大阪"}, {"Nagoya", "名古屋"}, {"Fukuoka", "福岡"},
            {"Hong Kong", "香港"}, {"Macau", "澳門"}, {"Macao", "澳門"}, {"Singapore", "新加坡"}, {"Bangkok", "曼谷"},
            {"Kuala Lumpur", "吉隆坡"}, {"Shanghai", "上海"}, {"Beijing", "北京"},
            // 美國
            {"New York", "紐約"}, {"Los Angeles", "洛杉磯"}, {"Las Vegas", "拉斯維加斯"}, {"Chicago", "芝加哥"},
            {"San Francisco", "舊金山"}, {"Boston", "波士頓"}, {"Seattle", "西雅圖"}, {"Atlanta", "亞特蘭大"},
            {"Houston", "休士頓"}, {"Dallas", "達拉斯"}, {"Miami", "邁阿密"}, {"Philadelphia", "費城"},
            {"Nashville", "納許維爾"},
            // 加拿大
            {"Toronto", "多倫多"}, {"Vancouver", "溫哥華"}, {"Montreal", "蒙特婁"},
            // 歐洲
            {"London", "倫敦"}, {"Manchester", "曼徹斯特"}, {"Dublin", "都柏林"}, {"Paris", "巴黎"},
            {"Berlin", "柏林"}, {"Munich", "慕尼黑"}, {"Amsterdam", "阿姆斯特丹"}, {"Brussels", "布魯塞爾"},
            {"Madrid", "馬德里"}, {"Barcelona", "巴塞隆納"}, {"Lisbon", "里斯本"}, {"Milan", "米蘭"},
            {"Rome", "羅馬"}, {"Vienna", "維也納"}, {"Zurich", "蘇黎世"}, {"Prague", "布拉格"},
            {"Warsaw", "華沙"}, {"Stockholm", "斯德哥爾摩"}, {"Copenhagen", "哥本哈根"},
            // 南美
            {"São Paulo", "聖保羅"}, {"Sao Paulo", "聖保羅"}, {"Rio de Janeiro", "里約熱內盧"},
            //大洋洲
            {"Sydney", "雪梨"}, {"Melbourne", "墨爾本"}, {"Auckland", "奧克蘭"}, {"Brisbane", "布里斯本"},
        };
        for (String[] p : pairs) {
            PLACES.put(p[0].toLowerCase(), p[1]);
        }
    }

    private static final int MAX_SHOWS = 15; // 每個網站最多列幾場

    public static List<Show> extract(String text) {
        String all = text == null ? "" : text;
        String lower = all.toLowerCase();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Taipei"));

        // 先找出所有日期（含開賣日），依照在文字中的位置排序
        List<int[]> hits = new ArrayList<>(); // {位置, 年(沒寫為 0), 月, 日}
        Matcher m = FULL_DATE.matcher(all);
        while (m.find()) {
            hits.add(new int[] { m.start(), Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)) });
        }
        m = MONTH_DAY.matcher(all);
        while (m.find()) {
            hits.add(new int[] { m.start(), 0, Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)) });
        }
        hits.sort((x, y) -> Integer.compare(x[0], y[0]));

        List<LocalDate> dates = new ArrayList<>();
        List<Integer> positions = new ArrayList<>();
        List<Integer> windowEnds = new ArrayList<>(); // 往後找地點時，最多找到下一個日期之前
        LocalDate last = null; // 前一個日期，用來推算「1月3日」這種沒寫年份的日期是哪一年
        for (int i = 0; i < hits.size(); i++) {
            int[] h = hits.get(i);
            LocalDate d;
            if (h[1] != 0) {
                d = toDate(h[1], h[2], h[3]);
            } else {
                d = toDate(last != null ? last.getYear() : today.getYear(), h[2], h[3]);
                // 比前一個日期早，代表跨年了（例如 2026/12/20 之後的 1月3日）
                if (d != null && last != null && d.isBefore(last)) d = d.plusYears(1);
                // 比今天早兩個月以上，代表跨年了（例如 2026/12/20 之後的 1月3日）
                if (d != null && last == null && d.isBefore(today.minusMonths(2))) d = d.plusYears(1);
            }
            if (d == null) continue;
            last = d;
            if (isShowDate(all, h[0])) {
                dates.add(d);
                positions.add(h[0]);
                windowEnds.add(i + 1 < hits.size() ? hits.get(i + 1)[0] : all.length());
            }
        }

        // 每個日期配上離它最近的地點，同一天同一個地點只留一筆
        Map<String, Show> unique = new LinkedHashMap<>();
        for (int i = 0; i < dates.size(); i++) {
            LocalDate d = dates.get(i);
            // 只要一年前到兩年後之間的日期，排除版權年份或很久以前的新聞
            if (d.isBefore(today.minusYears(1)) || d.isAfter(today.plusYears(2))) continue;
            String place = findPlace(lower, positions.get(i), windowEnds.get(i));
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

        shows.sort((a, b) -> a.date.compareTo(b.date));
        return shows.size() > MAX_SHOWS ? shows.subList(0, MAX_SHOWS) : shows;
    }

    // 找日期附近、離日期最近的地點：先找日期後面（到下一個日期為止，最多 60 字），找不到再找前面 40 字
    private static String findPlace(String lower, int pos, int nextDatePos) {
        String after = lower.substring(pos, Math.min(nextDatePos, pos + 60));
        String bestAfter = "";
        int bestIdx = Integer.MAX_VALUE, bestLen = 0;
        for (Map.Entry<String, String> e : PLACES.entrySet()) {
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
        for (Map.Entry<String, String> e : PLACES.entrySet()) {
            int idx = before.lastIndexOf(e.getKey());
            if (idx < 0) continue;
            int end = idx + e.getKey().length(); // 越靠近日期越好；結尾相同時取比較長的名稱
            if (end > bestEnd || (end == bestEnd && e.getKey().length() > bestLen)) {
                bestBefore = e.getValue(); bestEnd = end; bestLen = e.getKey().length();
            }
        }
        return bestBefore;
    }

    private static boolean isShowDate(String text, int pos) {
        String before = text.substring(Math.max(0, pos - 12), pos);
        return !NOT_SHOW_DATE.matcher(before).find();
    }

    private static LocalDate toDate(int y, int mo, int d) {
        try {
            return LocalDate.of(y, mo, d);
        } catch (Exception e) {
            return null; // 無效日期，例如 2026/2/30
        }
    }
}