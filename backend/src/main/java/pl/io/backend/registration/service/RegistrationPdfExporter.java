package pl.io.backend.registration.service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.librepdf.openpdf.fonts.Liberation;
import org.springframework.stereotype.Component;
import pl.io.backend.registration.domain.RegistrationStatus;
import pl.io.backend.registration.dto.RegistrationResponse;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Component
public class RegistrationPdfExporter {

    private static final ZoneId WARSAW_ZONE = ZoneId.of("Europe/Warsaw");
    private static final DateTimeFormatter DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(WARSAW_ZONE);

    private static final Color PRIMARY_COLOR = new Color(30, 58, 95);
    private static final Color ALT_ROW_COLOR = new Color(244, 247, 250);
    private static final Color BORDER_COLOR = new Color(210, 218, 226);
    private static final Color MUTED_TEXT_COLOR = new Color(100, 110, 125);

    public byte[] export(
            UUID eventId,
            int participantLimit,
            List<RegistrationResponse> mainList,
            List<RegistrationResponse> waitingList
    ) {
        return export(eventId, participantLimit, mainList, waitingList, Map.of());
    }

    public byte[] export(
            UUID eventId,
            int participantLimit,
            List<RegistrationResponse> mainList,
            List<RegistrationResponse> waitingList,
            Map<UUID, String> userDisplayNames
    ) {
        Objects.requireNonNull(eventId, "eventId must not be null");
        List<RegistrationResponse> safeMainList = mainList == null ? List.of() : mainList;
        List<RegistrationResponse> safeWaitingList = waitingList == null ? List.of() : waitingList;
        Map<UUID, String> safeDisplayNames = userDisplayNames == null ? Map.of() : userDisplayNames;

        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 36, 36, 40, 40);
            PdfWriter.getInstance(document, outputStream);
            document.open();

            Font titleFont = createFont(Liberation.SANS_BOLD, 16, PRIMARY_COLOR);
            Font sectionFont = createFont(Liberation.SANS_BOLD, 12, PRIMARY_COLOR);
            Font metaFont = createFont(Liberation.SANS, 10, MUTED_TEXT_COLOR);
            Font tableHeaderFont = createFont(Liberation.SANS_BOLD, 10, Color.WHITE);
            Font cellFont = createFont(Liberation.SANS, 9, Color.DARK_GRAY);
            Font emptyNoticeFont = createFont(Liberation.SANS_ITALIC, 10, MUTED_TEXT_COLOR);

            Paragraph title = new Paragraph("EduEvent — Lista uczestników wydarzenia", titleFont);
            title.setSpacingAfter(8f);
            document.add(title);

            int availableSlots = Math.max(0, participantLimit - safeMainList.size());
            document.add(createMetaParagraph("ID wydarzenia: " + eventId, metaFont, 2f));
            document.add(createMetaParagraph(
                    "Data wygenerowania: " + DATE_TIME_FORMATTER.format(Instant.now()) + " (Europe/Warsaw)",
                    metaFont,
                    2f
            ));
            document.add(createMetaParagraph(
                    "Podsumowanie: Lista główna: %d / %d  |  Lista rezerwowa: %d  |  Wolne miejsca: %d"
                            .formatted(safeMainList.size(), participantLimit, safeWaitingList.size(), availableSlots),
                    metaFont,
                    16f
            ));

            addSectionHeading(document, "Lista główna (" + safeMainList.size() + ")", sectionFont);
            if (safeMainList.isEmpty()) {
                document.add(createEmptyNotice("Brak uczestników na liście głównej.", emptyNoticeFont));
            } else {
                document.add(buildTable(
                        new String[]{"Lp.", "Uczestnik", "Status", "Data zapisu (Europe/Warsaw)"},
                        safeMainList,
                        safeDisplayNames,
                        false,
                        tableHeaderFont,
                        cellFont
                ));
            }

            Paragraph spacer = new Paragraph(" ");
            spacer.setSpacingBefore(6f);
            document.add(spacer);

            addSectionHeading(document, "Lista rezerwowa (" + safeWaitingList.size() + ")", sectionFont);
            if (safeWaitingList.isEmpty()) {
                document.add(createEmptyNotice("Lista rezerwowa jest pusta.", emptyNoticeFont));
            } else {
                document.add(buildTable(
                        new String[]{"Pozycja", "Uczestnik", "Status", "Data zapisu (Europe/Warsaw)"},
                        safeWaitingList,
                        safeDisplayNames,
                        true,
                        tableHeaderFont,
                        cellFont
                ));
            }

            document.close();
            return outputStream.toByteArray();
        } catch (DocumentException | IOException ex) {
            throw new IllegalStateException("Failed to generate participants PDF for event " + eventId, ex);
        }
    }

    private Paragraph createMetaParagraph(String text, Font font, float spacingAfter) {
        Paragraph paragraph = new Paragraph(text, font);
        paragraph.setSpacingAfter(spacingAfter);
        return paragraph;
    }

    private void addSectionHeading(Document document, String heading, Font font) throws DocumentException {
        Paragraph section = new Paragraph(heading, font);
        section.setSpacingBefore(4f);
        section.setSpacingAfter(6f);
        document.add(section);
    }

    private Paragraph createEmptyNotice(String text, Font font) {
        Paragraph notice = new Paragraph(text, font);
        notice.setSpacingAfter(10f);
        return notice;
    }

    private PdfPTable buildTable(
            String[] headers,
            List<RegistrationResponse> entries,
            Map<UUID, String> userDisplayNames,
            boolean useQueuePosition,
            Font headerFont,
            Font cellFont
    ) throws DocumentException {
        PdfPTable table = new PdfPTable(4);
        table.setWidthPercentage(100f);
        table.setWidths(new float[]{1.0f, 4.4f, 2.0f, 2.6f});
        table.setHeaderRows(1);

        for (String header : headers) {
            PdfPCell headerCell = new PdfPCell(new Phrase(header, headerFont));
            headerCell.setBackgroundColor(PRIMARY_COLOR);
            headerCell.setBorderColor(PRIMARY_COLOR);
            headerCell.setPadding(6f);
            headerCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            table.addCell(headerCell);
        }

        for (int i = 0; i < entries.size(); i++) {
            RegistrationResponse entry = entries.get(i);
            Color rowBackground = (i % 2 == 1) ? ALT_ROW_COLOR : Color.WHITE;

            String indexLabel = useQueuePosition && entry.queuePosition() != null
                    ? "#" + entry.queuePosition()
                    : String.valueOf(i + 1);
            String formattedDate = entry.createdAt() != null
                    ? DATE_TIME_FORMATTER.format(entry.createdAt())
                    : "-";
            String participantLabel = formatParticipant(entry.userId(), userDisplayNames);

            addBodyCell(table, indexLabel, cellFont, rowBackground, Element.ALIGN_CENTER);
            addBodyCell(table, participantLabel, cellFont, rowBackground, Element.ALIGN_LEFT);
            addBodyCell(table, formatStatus(entry.status()), cellFont, rowBackground, Element.ALIGN_CENTER);
            addBodyCell(table, formattedDate, cellFont, rowBackground, Element.ALIGN_CENTER);
        }

        return table;
    }

    private String formatParticipant(UUID userId, Map<UUID, String> userDisplayNames) {
        if (userId == null) {
            return "-";
        }
        String displayName = userDisplayNames.get(userId);
        if (displayName == null || displayName.isBlank() || displayName.equals(userId.toString())) {
            return userId.toString();
        }
        return displayName + "\n" + userId;
    }

    private void addBodyCell(PdfPTable table, String value, Font font, Color backgroundColor, int horizontalAlignment) {
        PdfPCell cell = new PdfPCell(new Phrase(value, font));
        cell.setBackgroundColor(backgroundColor);
        cell.setBorderColor(BORDER_COLOR);
        cell.setPadding(5f);
        cell.setHorizontalAlignment(horizontalAlignment);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        table.addCell(cell);
    }

    private String formatStatus(RegistrationStatus status) {
        if (status == null) {
            return "-";
        }
        return switch (status) {
            case MAIN_LIST -> "Lista główna";
            case WAITING_LIST -> "Lista rezerwowa";
            case CANCELLED -> "Anulowany";
        };
    }

    private Font createFont(Liberation liberationFont, int size, Color color) {
        try {
            Font font = liberationFont.create(size);
            font.setColor(color);
            return font;
        } catch (IOException | DocumentException ex) {
            try {
                BaseFont fallback = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.CP1250, BaseFont.NOT_EMBEDDED);
                return new Font(fallback, size, Font.NORMAL, color);
            } catch (IOException | DocumentException fallbackEx) {
                return new Font(Font.HELVETICA, size, Font.NORMAL, color);
            }
        }
    }
}
