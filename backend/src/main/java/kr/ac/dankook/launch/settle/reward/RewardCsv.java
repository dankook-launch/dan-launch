package kr.ac.dankook.launch.settle.reward;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.List;

final class RewardCsv {
    private RewardCsv() {}

    static byte[] encode(List<RewardQueryService.ExportRow> rows) {
        var csv = new StringBuilder("\uFEFF이름,이메일,후원금액,후원일,혜택,지급상태,코드/링크\r\n");
        for (var export : rows) {
            var r = export.row();
            csv.append(cell(r.name())).append(',').append(cell(r.email())).append(',')
                    .append(r.amount()).append(',')
                    .append(cell(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(r.pledgedAt()))).append(',')
                    .append(cell(export.benefitName())).append(',')
                    .append(cell(r.deliveryStatus()==null ? "UNDELIVERED" : r.deliveryStatus())).append(',')
                    .append(cell(r.codeUrl())).append("\r\n");
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String cell(String value) {
        if (value==null) value="";
        // CSV quoting alone does not prevent a spreadsheet from evaluating a formula.
        String leading = value.stripLeading();
        if (!leading.isEmpty() && "=+-@".indexOf(leading.charAt(0))>=0
                || !value.isEmpty() && "\t\r\n".indexOf(value.charAt(0))>=0) value="'"+value;
        return "\""+value.replace("\"","\"\"")+"\"";
    }
}
