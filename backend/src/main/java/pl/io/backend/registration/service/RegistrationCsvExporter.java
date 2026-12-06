package pl.io.backend.registration.service;

import org.springframework.stereotype.Component;
import pl.io.backend.registration.domain.RegistrationStatus;
import pl.io.backend.registration.dto.RegistrationResponse;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Component
public class RegistrationCsvExporter {

    private static final String UTF8_BOM = "\uFEFF";
    private static final String LINE_SEPARATOR = "\r\n";
    private static final ZoneId WARSAW_ZONE = ZoneId.of("Europe/Warsaw");
    private static final DateTimeFormatter DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(WARSAW_ZONE);

    public byte[] export(
            UUID eventId,
            List<RegistrationResponse> mainList,
            List<RegistrationResponse> waitingList
    ) {
        Objects.requireNonNull(eventId, "eventId must not be null");
        List<RegistrationResponse> safeMainList = mainList == null ? List.of() : mainList;
        List<RegistrationResponse> safeWaitingList = waitingList == null ? List.of() : waitingList;

        StringBuilder csv = new StringBuilder();
        csv.append(UTF8_BOM);
        appendRow(csv,
                "Lp",
                "Lista",
                "Pozycja w kolejce",
                "ID uczestnika",
                "ID wydarzenia",
                "Status",
                "Data zapisu (Europe/Warsaw)"
        );

        int rowNumber = 1;
        for (RegistrationResponse entry : safeMainList) {
            appendEntry(csv, rowNumber++, "Lista główna", "", eventId, entry);
        }
        for (int i = 0; i < safeWaitingList.size(); i++) {
            RegistrationResponse entry = safeWaitingList.get(i);
            String queuePos = entry.queuePosition() != null
                    ? String.valueOf(entry.queuePosition())
                    : String.valueOf(i + 1);
            appendEntry(csv, rowNumber++, "Lista rezerwowa", queuePos, eventId, entry);
        }

        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private void appendEntry(
            StringBuilder csv,
            int rowNumber,
            String listLabel,
            String queuePosition,
            UUID eventId,
            RegistrationResponse entry
    ) {
        String userId = entry.userId() != null ? entry.userId().toString() : "";
        String entryEventId = entry.eventId() != null ? entry.eventId().toString() : eventId.toString();
        String status = formatStatus(entry.status());
        String formattedDate = entry.createdAt() != null ? DATE_TIME_FORMATTER.format(entry.createdAt()) : "";

        appendRow(csv,
                String.valueOf(rowNumber),
                listLabel,
                queuePosition,
                userId,
                entryEventId,
                status,
                formattedDate
        );
    }

    private void appendRow(StringBuilder csv, String... columns) {
        for (int i = 0; i < columns.length; i++) {
            if (i > 0) {
                csv.append(',');
            }
            csv.append(escape(columns[i]));
        }
        csv.append(LINE_SEPARATOR);
    }

    private String escape(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuoting = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuoting) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private String formatStatus(RegistrationStatus status) {
        return status == null ? "" : status.name();
    }
}
