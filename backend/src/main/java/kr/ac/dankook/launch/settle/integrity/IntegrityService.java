package kr.ac.dankook.launch.settle.integrity;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IntegrityService {
    public record Check(String code, String title, boolean ok, List<Map<String,Object>> violations) {}
    private static final List<String> TITLES=List.of("지갑 잔액 = 원장", "정원 = 남은 자리 + 부여",
            "보관 지갑 = 유효 후원액 − 지급 정산액", "정산 산식·포함 결제·원장");
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final String sql;
    public IntegrityService(JdbcTemplate jdbc, ObjectMapper json) throws IOException {
        this.jdbc=jdbc; this.json=json;
        String source=new ClassPathResource("settle/integrity.sql").getContentAsString(StandardCharsets.UTF_8);
        List<String> statements=Arrays.stream(source.split(";")).filter(s -> !s.isBlank()).toList();
        if (statements.size()!=4) throw new IllegalStateException("정합성 검사 SQL은 4개여야 합니다.");
        List<String> checks=new ArrayList<>();
        for (int i=0;i<4;i++) checks.add("SELECT "+i+" AS check_index,row_to_json(v)::text AS violation FROM (\n"+statements.get(i)+"\n) v");
        // 단일 SQL 문이므로 READ COMMITTED에서도 네 검사가 같은 DB 스냅샷을 본다.
        sql=String.join("\nUNION ALL\n",checks);
    }
    @Transactional(readOnly=true)
    public List<Check> check() {
        List<List<Map<String,Object>>> rows=new ArrayList<>();
        for (int i=0;i<4;i++) rows.add(new ArrayList<>());
        jdbc.query(sql, (org.springframework.jdbc.core.RowCallbackHandler) r -> {
            try { rows.get(r.getInt("check_index")).add(json.readValue(r.getString("violation"),new TypeReference<Map<String,Object>>() {})); }
            catch (IOException e) { throw new UncheckedIOException(e); }
        });
        List<Check> result=new ArrayList<>();
        for (int i=0;i<4;i++) result.add(new Check("IC-"+(i+1),TITLES.get(i),rows.get(i).isEmpty(),List.copyOf(rows.get(i))));
        return List.copyOf(result);
    }
}
