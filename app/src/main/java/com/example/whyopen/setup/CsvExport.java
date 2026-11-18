package com.example.whyopen.setup;

import com.example.whyopen.data.Reason;
import com.example.whyopen.data.UsageSession;
import com.example.whyopen.home.HomeModel;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 사용 기록을 CSV(쉼표로 나눈 표) 글자로 만든다. 엑셀·구글 시트에서 열 수 있다.
 * Android 클래스를 쓰지 않아서 JUnit으로 바로 테스트할 수 있다.
 */
public final class CsvExport {

    private CsvExport() { }

    /** 패키지 이름을 사람이 읽는 앱 이름으로 바꿔 주는 것 */
    public interface AppNames {
        String nameOf(String packageName);
    }

    public static final String HEADER = "날짜,시작,종료,앱,패키지,사용 시간(초),이유,직접 쓴 글,건너뜀";

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** @param sessions 내보낼 기록 (받은 순서 그대로 적는다) */
    public static String build(List<UsageSession> sessions, List<Reason> reasons, AppNames apps, ZoneId zone) {
        Map<Long, String> labels = new HashMap<>();
        for (Reason r : reasons) labels.put(r.id, r.label);

        StringBuilder out = new StringBuilder();
        out.append('\uFEFF');   // 엑셀이 한글을 깨뜨리지 않도록 맨 앞에 넣는 표시(BOM)
        out.append(HEADER).append("\r\n");
        for (UsageSession s : sessions) {
            ZonedDateTime start = Instant.ofEpochMilli(s.startTime).atZone(zone);
            String end = s.endTime == null ? "" : TIME.format(Instant.ofEpochMilli(s.endTime).atZone(zone));
            long key = HomeModel.keyOf(s);
            String reason = key == HomeModel.KEY_NONE ? "" : HomeModel.labelOf(key, labels);

            out.append(DATE.format(start)).append(',')
                    .append(TIME.format(start)).append(',')
                    .append(end).append(',')
                    .append(cell(apps.nameOf(s.packageName))).append(',')
                    .append(cell(s.packageName)).append(',')
                    .append(s.durationMs / 1000).append(',')
                    .append(cell(reason)).append(',')
                    .append(cell(HomeModel.hasMemo(s) ? s.memo.trim() : "")).append(',')
                    .append(s.skipped ? "예" : "아니오")
                    .append("\r\n");
        }
        return out.toString();
    }

    /** 쉼표·따옴표·줄바꿈이 들어 있는 칸은 따옴표로 감싼다 (CSV 규칙) */
    static String cell(String value) {
        if (value == null) return "";
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
