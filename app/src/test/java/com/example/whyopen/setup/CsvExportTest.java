package com.example.whyopen.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.whyopen.data.Reason;
import com.example.whyopen.data.UsageSession;

import org.junit.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** CSV 내보내기 테스트 — Android Studio에서 클래스 이름 옆 ▶ 버튼으로 실행 */
public class CsvExportTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private static UsageSession session(String pkg, Long reasonId, String memo, boolean skipped, boolean ended) {
        long start = LocalDateTime.of(2026, 11, 18, 14, 31, 5).atZone(ZONE).toInstant().toEpochMilli();
        UsageSession s = new UsageSession(pkg, start);
        s.reasonId = reasonId;
        s.memo = memo;
        s.skipped = skipped;
        s.durationMs = 125_000L;
        s.endTime = ended ? start + s.durationMs : null;
        return s;
    }

    private static List<Reason> reasons() {
        Reason r = new Reason("심심해서", 0);
        r.id = 1;
        return Collections.singletonList(r);
    }

    private static String[] lines(String csv) {
        return csv.substring(1).split("\r\n");   // 맨 앞의 BOM 한 글자를 떼고 줄 단위로
    }

    @Test
    public void build_머리줄과_기본_줄() {
        String csv = CsvExport.build(Collections.singletonList(session("insta", 1L, null, false, true)),
                reasons(), pkg -> "인스타그램", ZONE);

        assertTrue(csv.charAt(0) == '\uFEFF');
        String[] lines = lines(csv);
        assertEquals(CsvExport.HEADER, lines[0]);
        assertEquals("2026-11-18,14:31:05,14:33:10,인스타그램,insta,125,심심해서,,아니오", lines[1]);
    }

    @Test
    public void build_직접_쓴_글과_건너뜀과_사용_중() {
        String csv = CsvExport.build(Arrays.asList(
                session("insta", null, "과제, \"자료\" 찾기", false, true),   // 쉼표·따옴표가 든 글
                session("insta", null, null, true, true),                    // 건너뜀
                session("insta", null, null, false, false)),                 // 아직 사용 중
                reasons(), pkg -> "인스타그램", ZONE);

        String[] lines = lines(csv);
        assertEquals("2026-11-18,14:31:05,14:33:10,인스타그램,insta,125,직접 입력,\"과제, \"\"자료\"\" 찾기\",아니오", lines[1]);
        assertEquals("2026-11-18,14:31:05,14:33:10,인스타그램,insta,125,,,예", lines[2]);
        assertEquals("2026-11-18,14:31:05,,인스타그램,insta,125,,,아니오", lines[3]);
    }
}
