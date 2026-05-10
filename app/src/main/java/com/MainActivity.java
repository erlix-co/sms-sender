package com.example.sms_sender;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.PendingIntent;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.telephony.SmsManager;
import android.text.method.LinkMovementMethod;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.documentfile.provider.DocumentFile;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class MainActivity extends Activity {
    private static final int REQUEST_CODE_PICK_FILE = 1;
    private static final String PREFS_NAME = "sms_sender_prefs";
    private static final String LOG_KEY = "delivery_log";
    private static final String SENT_TOTAL_KEY = "sent_total";
    private static final String FAILED_TOTAL_KEY = "failed_total";
    private static final String SCHEDULED_TIME_KEY = "scheduled_time_millis";
    private static final String TEMPLATE_HISTORY_KEY = "template_history";
    private static final String CONSENT_ACCEPTED_KEY = "sms_consent_accepted";
    private static final int LOG_MAX_CHARS = 7000;
    private static final int SMS_SCHEDULE_REQUEST_CODE = 9011;
    private static final int TEMPLATE_LIMIT = 10;
    private static final String IMPORTED_FILE_PREFIX = "selected_input_";

    private static final Pattern TOKEN_PATTERN = Pattern.compile("\\[(.+?)]");

    private Uri dataUri = null;
    private EditText messageTemplateEditText;
    private EditText thresholdEditText;
    private TextView scheduledTimeTextView;
    private EditText maxMessagesPerApprovalEditText;
    private long scheduledTimeMillis = -1L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        messageTemplateEditText = findViewById(R.id.messageTemplateEditText);
        thresholdEditText = findViewById(R.id.thresholdEditText);
        maxMessagesPerApprovalEditText = findViewById(R.id.maxMessagesPerApprovalEditText);
        scheduledTimeTextView = findViewById(R.id.scheduledTimeTextView);
        Button loadButton = findViewById(R.id.loadCsvButton);
        Button sendButton = findViewById(R.id.sendSmsButton);
        Button scheduleButton = findViewById(R.id.scheduleButton);
        Button logButton = findViewById(R.id.logButton);
        Button templatesButton = findViewById(R.id.templatesButton);
        Button helpButton = findViewById(R.id.helpButton);
        TextView amountFilterHelpButton = findViewById(R.id.amountFilterHelpButton);
        TextView maxMessagesHelpButton = findViewById(R.id.maxMessagesHelpButton);
        TextView poweredByTextView = findViewById(R.id.poweredByTextView);

        loadScheduledTimeFromPrefs();
        poweredByTextView.setMovementMethod(LinkMovementMethod.getInstance());

        helpButton.setOnClickListener(v -> new AlertDialog.Builder(MainActivity.this)
                .setTitle(getString(R.string.dialog_title))
                .setMessage(getString(R.string.dialog_text))
                .setPositiveButton(getString(R.string.dialog_ok), null)
                .show());
        amountFilterHelpButton.setOnClickListener(v -> new AlertDialog.Builder(MainActivity.this)
                .setTitle(getString(R.string.threshold_help_title))
                .setMessage(getString(R.string.threshold_help_body))
                .setPositiveButton(getString(R.string.dialog_ok), null)
                .show());
        maxMessagesHelpButton.setOnClickListener(v -> new AlertDialog.Builder(MainActivity.this)
                .setTitle(getString(R.string.max_messages_help_title))
                .setMessage(getString(R.string.max_messages_help_body))
                .setPositiveButton(getString(R.string.dialog_ok), null)
                .show());

        loadButton.setOnClickListener(v -> pickDataFile());
        sendButton.setOnClickListener(v -> ensureConsentAndPermissionThenPreviewAndSend());
        scheduleButton.setOnClickListener(v -> handleScheduleButton());
        logButton.setOnClickListener(v -> showLogDialog());
        templatesButton.setOnClickListener(v -> showTemplatesDialog());
    }

    private void ensureConsentAndPermissionThenPreviewAndSend() {
        if (dataUri == null) {
            Toast.makeText(this, getString(R.string.toast_file_not_loaded), Toast.LENGTH_LONG).show();
            return;
        }
        if (!isConsentAccepted()) {
            showConsentDialog();
            return;
        }
        if (!requestSmsPermissionIfNeeded()) {
            Toast.makeText(this, getString(R.string.toast_sms_permission_required), Toast.LENGTH_LONG).show();
            return;
        }

        String template = messageTemplateEditText.getText().toString();
        if (template.trim().isEmpty()) {
            Toast.makeText(this, getString(R.string.toast_template_required), Toast.LENGTH_LONG).show();
            return;
        }

        PreparedBatch batch = prepareBatchForSending(template, getThresholdValue());
        if (batch == null || batch.messages.isEmpty()) {
            Toast.makeText(this, getString(R.string.toast_no_messages_ready), Toast.LENGTH_LONG).show();
            return;
        }

        showFirstMessagePreview(batch);
    }

    private void showFirstMessagePreview(PreparedBatch batch) {
        String firstMessage = batch.messages.get(0).messageText;
        boolean isScheduled = scheduledTimeMillis > System.currentTimeMillis();
        String scheduleNotice = isScheduled
                ? getString(R.string.schedule_no_additional_confirmation_notice)
                : "";
        String previewText = getString(
                R.string.preview_body_detailed,
                firstMessage,
                batch.messages.size(),
                batch.skippedEmptyCells,
                batch.skippedMissingPhone,
                batch.skippedByThreshold,
                scheduleNotice
        );
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.preview_title))
                .setMessage(previewText)
                .setNegativeButton(getString(R.string.preview_cancel), null)
                .setPositiveButton(getString(R.string.preview_confirm), (dialog, which) -> {
                    saveTemplateIfNeeded(messageTemplateEditText.getText().toString());
                    if (isScheduled) {
                        showSchedulingNoExtraApprovalDialog();
                    } else {
                        sendPreparedBatchNow(batch);
                    }
                })
                .show();
    }

    private void sendPreparedBatchNow(PreparedBatch batch) {
        int maxMessagesPerApproval = getMaxMessagesPerApproval();
        if (maxMessagesPerApproval <= 0) {
            new AlertDialog.Builder(this)
                    .setTitle(getString(R.string.unlimited_send_warning_title))
                    .setMessage(getString(R.string.unlimited_send_warning_message))
                    .setNegativeButton(getString(R.string.preview_cancel), null)
                    .setPositiveButton(getString(R.string.preview_confirm), (dialog, which) ->
                            sendBatchWithApprovals(batch, 0, Integer.MAX_VALUE, new SendRuntimeStats(), true))
                    .show();
            return;
        }
        sendBatchWithApprovals(batch, 0, maxMessagesPerApproval, new SendRuntimeStats(), false);
    }

    private void sendBatchWithApprovals(PreparedBatch batch, int startIndex, int chunkSize, SendRuntimeStats stats, boolean unlimitedMode) {
        SmsManager smsManager = SmsManager.getDefault();
        int endExclusive = unlimitedMode ? batch.messages.size() : Math.min(startIndex + chunkSize, batch.messages.size());
        for (int i = startIndex; i < endExclusive; i++) {
            MessageItem item = batch.messages.get(i);
            try {
                sendSmsWithoutLengthLimit(smsManager, item.phone, item.messageText);
                stats.sent++;
                appendToLog("OK: " + item.phone + " | " + truncateForLog(item.messageText));
            } catch (Exception e) {
                stats.failed++;
                appendToLog("FAIL: " + item.phone + " | " + e.getMessage());
                Toast.makeText(this, getString(R.string.toast_sms_error, item.phone), Toast.LENGTH_SHORT).show();
            }
        }

        if (endExclusive >= batch.messages.size()) {
            finishSendingFlow(batch, stats, false);
            return;
        }

        int remaining = batch.messages.size() - endExclusive;
        int nextChunk = Math.min(chunkSize, remaining);
        String message = getString(
                R.string.continue_send_message,
                stats.sent,
                stats.failed,
                batch.messages.size(),
                nextChunk,
                remaining
        );
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.continue_send_title))
                .setMessage(message)
                .setNegativeButton(getString(R.string.preview_cancel), (dialog, which) ->
                        finishSendingFlow(batch, stats, true))
                .setPositiveButton(getString(R.string.continue_send_confirm), (dialog, which) ->
                        sendBatchWithApprovals(batch, endExclusive, chunkSize, stats, false))
                .show();
    }

    private void finishSendingFlow(PreparedBatch batch, SendRuntimeStats stats, boolean stoppedByUser) {
        incrementCounters(stats.sent, stats.failed);
        String summary = String.format(
                Locale.getDefault(),
                "SUMMARY: sent=%d, failed=%d, ready=%d, skippedEmpty=%d, skippedNoPhone=%d, skippedThreshold=%d, stoppedByUser=%s, totalRows=%d",
                stats.sent,
                stats.failed,
                batch.messages.size(),
                batch.skippedEmptyCells,
                batch.skippedMissingPhone,
                batch.skippedByThreshold,
                String.valueOf(stoppedByUser),
                batch.totalRows
        );
        appendToLog(summary);
        Toast.makeText(
                this,
                getString(
                        R.string.toast_sent_summary_detailed,
                        stats.sent,
                        stats.failed,
                        batch.messages.size(),
                        batch.skippedEmptyCells + batch.skippedMissingPhone + batch.skippedByThreshold
                ),
                Toast.LENGTH_LONG
        ).show();
        if (!stoppedByUser) {
            resetSelectedDataSourceState();
        }
    }

    private int getMaxMessagesPerApproval() {
        String raw = maxMessagesPerApprovalEditText.getText().toString().trim();
        if (raw.isEmpty()) {
            return 0;
        }
        try {
            int value = Integer.parseInt(raw);
            return Math.max(value, 0);
        } catch (Exception ignored) {
            return 0;
        }
    }

    private void showSchedulingNoExtraApprovalDialog() {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.schedule_warning_title))
                .setMessage(getString(R.string.schedule_warning_body))
                .setNegativeButton(getString(R.string.preview_cancel), null)
                .setPositiveButton(getString(R.string.schedule_warning_confirm), (dialog, which) -> schedulePreparedBatch())
                .show();
    }

    private PreparedBatch prepareBatchForSending(String template, double threshold) {
        try {
            ParsedTable table = parseDataFile(dataUri);
            if (table == null || table.rows.isEmpty()) {
                return null;
            }
            PreparedBatch batch = new PreparedBatch();
            batch.totalRows = table.rows.size();

            for (Map<String, String> row : table.rows) {
                if (hasAnyEmptyCell(row)) {
                    batch.skippedEmptyCells++;
                    appendToLog("SKIP EMPTY CELL: " + getFirstColumnValue(row, table.firstHeaderKey));
                    continue;
                }
                String phone = getPhoneValue(row);
                if (phone.isEmpty()) {
                    batch.skippedMissingPhone++;
                    continue;
                }
                if (!passesThreshold(row, threshold)) {
                    batch.skippedByThreshold++;
                    continue;
                }
                String message = applyTemplate(template, row);
                batch.messages.add(new MessageItem(phone, message));
            }
            return batch;
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.toast_error_general, e.getMessage()), Toast.LENGTH_LONG).show();
            return null;
        }
    }

    private boolean passesThreshold(Map<String, String> row, double threshold) {
        if (threshold <= 0) {
            return true;
        }
        String amountRaw = getByAliases(row, "סכום", "amount", "balance", "total", "debt");
        if (amountRaw.isEmpty()) {
            return true;
        }
        try {
            double amount = Double.parseDouble(amountRaw.replace("€", "").replace("₪", "").replace("EUR", "").trim());
            return amount >= threshold;
        } catch (Exception ignored) {
            return false;
        }
    }

    private String applyTemplate(String template, Map<String, String> row) {
        Matcher matcher = TOKEN_PATTERN.matcher(template);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String key = normalizeHeader(matcher.group(1));
            String value = row.getOrDefault(key, "");
            matcher.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private String getPhoneValue(Map<String, String> row) {
        return normalizePhoneNumber(getByAliases(row, "טלפון", "פלאפון", "נייד", "phone", "mobile", "cell", "tel"));
    }

    private String getByAliases(Map<String, String> row, String... aliases) {
        for (String alias : aliases) {
            String value = row.get(normalizeHeader(alias));
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "";
    }

    private ParsedTable parseDataFile(Uri uri) throws Exception {
        String fileName = getFileName(uri).toLowerCase(Locale.ROOT);
        if (fileName.endsWith(".xlsx")) {
            return parseXlsx(uri);
        }
        if (fileName.endsWith(".csv")) {
            return parseCsv(uri);
        }
        String mime = getMimeType(uri);
        if ("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet".equals(mime)) {
            return parseXlsx(uri);
        }
        if ("text/csv".equals(mime)
                || "text/comma-separated-values".equals(mime)
                || "application/csv".equals(mime)
                || "application/vnd.ms-excel".equals(mime)) {
            return parseCsv(uri);
        }
        try {
            ParsedTable xlsx = parseXlsx(uri);
            if (xlsx != null) {
                return xlsx;
            }
        } catch (Exception ignored) {
        }
        try {
            ParsedTable csv = parseCsv(uri);
            if (csv != null) {
                return csv;
            }
        } catch (Exception ignored) {
        }
        throw new IllegalArgumentException(getString(R.string.toast_invalid_file_type));
    }

    private ParsedTable parseCsv(Uri uri) throws Exception {
        try (InputStream inputStream = getContentResolver().openInputStream(uri)) {
            if (inputStream == null) {
                return null;
            }
            String csvText = decodeCsvBytes(readAllBytes(inputStream));
            return parseDelimitedText(csvText);
        }
    }

    private ParsedTable parseDelimitedText(String text) throws Exception {
        char[] delimiters = new char[]{',', ';', '\t'};
        ParsedTable bestTable = null;
        int bestScore = Integer.MIN_VALUE;
        for (char delimiter : delimiters) {
            ParsedTable table = parseDelimitedTextWithDelimiter(text, delimiter);
            if (table == null) {
                continue;
            }
            int score = scoreParsedTable(table);
            if (score > bestScore) {
                bestScore = score;
                bestTable = table;
            }
        }
        return bestTable;
    }

    private ParsedTable parseDelimitedTextWithDelimiter(String text, char delimiter) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8
        ));
        ArrayList<List<String>> rows = new ArrayList<>();
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.trim().isEmpty()) {
                continue;
            }
            List<String> cols = parseDelimitedRow(line, delimiter);
            if (isRowEmpty(cols)) {
                continue;
            }
            rows.add(cols);
        }
        if (rows.isEmpty()) {
            return null;
        }
        int headerIndex = findBestHeaderIndex(rows);
        if (headerIndex < 0) {
            return null;
        }
        List<String> headers = rows.get(headerIndex);
        if (!hasPhoneHeader(headers)) {
            return null;
        }
        ParsedTable table = new ParsedTable();
        table.firstHeaderKey = getFirstHeaderKey(headers);
        for (int i = headerIndex + 1; i < rows.size(); i++) {
            List<String> cols = rows.get(i);
            if (isRowEmpty(cols)) {
                continue;
            }
            HashMap<String, String> mapped = new HashMap<>(buildRowMap(headers, cols));
            if (mapped.isEmpty()) {
                continue;
            }
            table.rows.add(mapped);
        }
        return table;
    }

    private int scoreParsedTable(ParsedTable table) {
        int rows = table.rows.size();
        int phoneRows = 0;
        int maxColumns = 0;
        for (Map<String, String> row : table.rows) {
            if (!getPhoneValue(row).isEmpty()) {
                phoneRows++;
            }
            if (row.size() > maxColumns) {
                maxColumns = row.size();
            }
        }
        return phoneRows * 100000 + maxColumns * 100 + Math.min(rows, 500);
    }

    private byte[] readAllBytes(InputStream inputStream) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = inputStream.read(buffer)) > 0) {
            bos.write(buffer, 0, read);
        }
        return bos.toByteArray();
    }

    private String decodeCsvBytes(byte[] bytes) {
        if (bytes.length >= 2) {
            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;
            if (b0 == 0xFF && b1 == 0xFE) {
                return new String(bytes, StandardCharsets.UTF_16LE);
            }
            if (b0 == 0xFE && b1 == 0xFF) {
                return new String(bytes, StandardCharsets.UTF_16BE);
            }
        }
        String utf8 = new String(bytes, StandardCharsets.UTF_8);
        if (utf8.indexOf('\uFFFD') >= 0) {
            return new String(bytes, java.nio.charset.Charset.forName("windows-1255"));
        }
        return utf8;
    }

    private String normalizePhoneNumber(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return "";
        }
        if (value.matches("^[+-]?\\d+(\\.\\d+)?([eE][+-]?\\d+)?$")) {
            try {
                value = new BigDecimal(value).stripTrailingZeros().toPlainString();
            } catch (Exception ignored) {
            }
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isDigit(c)) {
                out.append(c);
            } else if (c == '+' && out.length() == 0) {
                out.append(c);
            }
        }
        return out.toString();
    }

    private ParsedTable parseXlsx(Uri uri) throws Exception {
        try (InputStream inputStream = getContentResolver().openInputStream(uri)) {
            if (inputStream == null) {
                return null;
            }
            return parseXlsxFromBytes(readAllBytes(inputStream));
        }
    }

    private ParsedTable parseXlsxFromBytes(byte[] bytes) throws Exception {
        HashMap<String, byte[]> entries = readZipEntries(new ByteArrayInputStream(bytes));
        byte[] sheetXml = entries.get("xl/worksheets/sheet1.xml");
        if (sheetXml == null) {
            return null;
        }
        List<String> sharedStrings = parseSharedStrings(entries.get("xl/sharedStrings.xml"));
        List<List<String>> rows = parseSheetRows(sheetXml, sharedStrings);
        if (rows.isEmpty()) {
            return null;
        }
        int headerIndex = firstNonEmptyRowIndex(rows);
        if (headerIndex < 0) {
            return null;
        }
        List<String> headers = rows.get(headerIndex);
        ParsedTable table = new ParsedTable();
        table.firstHeaderKey = getFirstHeaderKey(headers);
        for (int i = headerIndex + 1; i < rows.size(); i++) {
            List<String> cols = rows.get(i);
            if (isRowEmpty(cols)) {
                continue;
            }
            table.rows.add(buildRowMap(headers, cols));
        }
        return table;
    }

    private HashMap<String, byte[]> readZipEntries(InputStream inputStream) throws Exception {
        HashMap<String, byte[]> map = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(inputStream)) {
            ZipEntry entry;
            byte[] buffer = new byte[4096];
            while ((entry = zis.getNextEntry()) != null) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                int read;
                while ((read = zis.read(buffer)) > 0) {
                    bos.write(buffer, 0, read);
                }
                map.put(entry.getName(), bos.toByteArray());
            }
        }
        return map;
    }

    private boolean looksLikeZipContainer(byte[] bytes) {
        return bytes.length >= 4
                && bytes[0] == 'P'
                && bytes[1] == 'K'
                && (bytes[2] == 3 || bytes[2] == 5 || bytes[2] == 7)
                && (bytes[3] == 4 || bytes[3] == 6 || bytes[3] == 8);
    }

    private List<String> parseSharedStrings(byte[] xmlBytes) throws Exception {
        ArrayList<String> strings = new ArrayList<>();
        if (xmlBytes == null) {
            return strings;
        }
        XmlPullParser parser = XmlPullParserFactory.newInstance().newPullParser();
        parser.setInput(new InputStreamReader(new ByteArrayInputStream(xmlBytes), StandardCharsets.UTF_8));
        int event = parser.getEventType();
        boolean insideT = false;
        StringBuilder current = new StringBuilder();
        while (event != XmlPullParser.END_DOCUMENT) {
            String name = parser.getName();
            if (event == XmlPullParser.START_TAG && "si".equals(name)) {
                current = new StringBuilder();
            } else if (event == XmlPullParser.START_TAG && "t".equals(name)) {
                insideT = true;
            } else if (event == XmlPullParser.TEXT && insideT) {
                current.append(parser.getText());
            } else if (event == XmlPullParser.END_TAG && "t".equals(name)) {
                insideT = false;
            } else if (event == XmlPullParser.END_TAG && "si".equals(name)) {
                strings.add(current.toString());
            }
            event = parser.next();
        }
        return strings;
    }

    private List<List<String>> parseSheetRows(byte[] xmlBytes, List<String> sharedStrings) throws Exception {
        ArrayList<List<String>> rows = new ArrayList<>();
        XmlPullParser parser = XmlPullParserFactory.newInstance().newPullParser();
        parser.setInput(new InputStreamReader(new ByteArrayInputStream(xmlBytes), StandardCharsets.UTF_8));
        int event = parser.getEventType();

        HashMap<Integer, String> currentRow = null;
        int maxCol = -1;
        boolean insideV = false;
        boolean insideInlineT = false;
        String cellType = "";
        int cellCol = -1;
        StringBuilder cellValue = new StringBuilder();

        while (event != XmlPullParser.END_DOCUMENT) {
            String name = parser.getName();
            if (event == XmlPullParser.START_TAG) {
                if ("row".equals(name)) {
                    currentRow = new HashMap<>();
                    maxCol = -1;
                } else if ("c".equals(name)) {
                    String ref = parser.getAttributeValue(null, "r");
                    cellType = parser.getAttributeValue(null, "t");
                    cellCol = refToCol(ref);
                    cellValue = new StringBuilder();
                } else if ("v".equals(name)) {
                    insideV = true;
                } else if ("t".equals(name) && "inlineStr".equals(cellType)) {
                    insideInlineT = true;
                }
            } else if (event == XmlPullParser.TEXT) {
                if (insideV || insideInlineT) {
                    cellValue.append(parser.getText());
                }
            } else if (event == XmlPullParser.END_TAG) {
                if ("v".equals(name)) {
                    insideV = false;
                } else if ("t".equals(name)) {
                    insideInlineT = false;
                } else if ("c".equals(name)) {
                    String value = cellValue.toString();
                    if ("s".equals(cellType)) {
                        try {
                            int idx = Integer.parseInt(value.trim());
                            value = (idx >= 0 && idx < sharedStrings.size()) ? sharedStrings.get(idx) : "";
                        } catch (Exception e) {
                            value = "";
                        }
                    }
                    if (currentRow != null && cellCol >= 0) {
                        currentRow.put(cellCol, value);
                        if (cellCol > maxCol) {
                            maxCol = cellCol;
                        }
                    }
                } else if ("row".equals(name) && currentRow != null) {
                    ArrayList<String> rowList = new ArrayList<>();
                    for (int i = 0; i <= maxCol; i++) {
                        rowList.add(currentRow.getOrDefault(i, ""));
                    }
                    rows.add(rowList);
                }
            }
            event = parser.next();
        }
        return rows;
    }

    private int refToCol(String ref) {
        if (ref == null || ref.isEmpty()) {
            return -1;
        }
        int col = 0;
        int i = 0;
        while (i < ref.length() && Character.isLetter(ref.charAt(i))) {
            col = col * 26 + (Character.toUpperCase(ref.charAt(i)) - 'A' + 1);
            i++;
        }
        return col - 1;
    }

    private boolean isRowEmpty(List<String> cols) {
        for (String c : cols) {
            if (!normalizeCell(c).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private int findBestHeaderIndex(List<List<String>> rows) {
        int limit = Math.min(rows.size(), 120);
        int bestIdx = -1;
        int bestScore = Integer.MIN_VALUE;
        for (int i = 0; i < limit; i++) {
            List<String> row = rows.get(i);
            if (isRowEmpty(row)) {
                continue;
            }
            int score = scoreHeaderRow(row);
            if (score > bestScore) {
                bestScore = score;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private int scoreHeaderRow(List<String> row) {
        int nonEmpty = 0;
        int score = 0;
        for (String cell : row) {
            String h = normalizeHeader(cell);
            if (h.isEmpty()) {
                continue;
            }
            nonEmpty++;
            if (isPhoneHeader(h)) {
                score += 200;
            } else if (isAmountHeader(h)) {
                score += 40;
            } else {
                score += 10;
            }
            if (h.length() > 40) {
                score -= 15;
            }
        }
        score += nonEmpty * 5;
        return score;
    }

    private boolean isPhoneHeader(String h) {
        return h.equals("טלפון") || h.equals("פלאפון") || h.equals("נייד")
                || h.equals("phone") || h.equals("mobile") || h.equals("cell") || h.equals("tel");
    }

    private boolean isAmountHeader(String h) {
        return h.equals("סכום") || h.equals("amount") || h.equals("balance")
                || h.equals("total") || h.equals("debt");
    }

    private boolean hasPhoneHeader(List<String> headers) {
        for (String header : headers) {
            if (isPhoneHeader(normalizeHeader(header))) {
                return true;
            }
        }
        return false;
    }

    private int firstNonEmptyRowIndex(List<List<String>> rows) {
        for (int i = 0; i < rows.size(); i++) {
            if (!isRowEmpty(rows.get(i))) {
                return i;
            }
        }
        return -1;
    }

    private Map<String, String> buildRowMap(List<String> headers, List<String> cols) {
        HashMap<String, String> map = new HashMap<>();
        int max = Math.max(headers.size(), cols.size());
        for (int i = 0; i < max; i++) {
            String header = i < headers.size() ? normalizeHeader(headers.get(i)) : "";
            if (header.isEmpty()) {
                continue;
            }
            String value = i < cols.size() ? normalizeCell(cols.get(i)) : "";
            map.put(header, value);
        }
        return map;
    }

    private String getFirstHeaderKey(List<String> headers) {
        for (String header : headers) {
            String normalized = normalizeHeader(header);
            if (!normalized.isEmpty()) {
                return normalized;
            }
        }
        return "";
    }

    private boolean hasAnyEmptyCell(Map<String, String> row) {
        for (String value : row.values()) {
            if (value == null || value.trim().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private String getFirstColumnValue(Map<String, String> row, String firstHeaderKey) {
        if (firstHeaderKey != null && !firstHeaderKey.isEmpty()) {
            String value = row.get(firstHeaderKey);
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "(empty)";
    }

    private List<String> parseCsvRow(String row) {
        return parseDelimitedRow(row, ',');
    }

    private List<String> parseDelimitedRow(String row, char delimiter) {
        ArrayList<String> values = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < row.length(); i++) {
            char c = row.charAt(i);
            if (c == '"') {
                if (inQuotes && i + 1 < row.length() && row.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == delimiter && !inQuotes) {
                values.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        values.add(cur.toString());
        return values;
    }

    private char detectDelimiter(String line) {
        int commas = countDelimiter(line, ',');
        int semicolons = countDelimiter(line, ';');
        int tabs = countDelimiter(line, '\t');
        if (tabs >= semicolons && tabs >= commas && tabs > 0) {
            return '\t';
        }
        if (semicolons >= commas && semicolons > 0) {
            return ';';
        }
        return ',';
    }

    private int countDelimiter(String line, char delimiter) {
        boolean inQuotes = false;
        int count = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == delimiter && !inQuotes) {
                count++;
            }
        }
        return count;
    }

    private String normalizeCell(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace('\u00A0', ' ')
                .replace('\u2007', ' ')
                .replace('\u202F', ' ')
                .trim();
    }

    private void pickDataFile() {
        resetSelectedDataSourceState();
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "text/csv",
                "text/comma-separated-values",
                "application/csv",
                "application/vnd.ms-excel",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        });
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(Intent.createChooser(intent, getString(R.string.picker_title)), REQUEST_CODE_PICK_FILE);
    }

    private void resetSelectedDataSourceState() {
        deleteImportedCacheFileIfOwned(dataUri);
        dataUri = null;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_CODE_PICK_FILE || resultCode != RESULT_OK || data == null) {
            return;
        }
        Uri sourceUri = data.getData();
        if (sourceUri == null) {
            return;
        }

        String name = getFileName(sourceUri);
        if (!isAllowedFileSelection(sourceUri, name)) {
            dataUri = null;
            Toast.makeText(this, getString(R.string.toast_invalid_file_type), Toast.LENGTH_LONG).show();
            return;
        }

        Uri importedUri = importSourceUriToCache(sourceUri, name);
        if (importedUri == null) {
            dataUri = null;
            Toast.makeText(this, getString(R.string.toast_error_general, "cannot import selected file"), Toast.LENGTH_LONG).show();
            return;
        }
        dataUri = importedUri;
        int rows = countRowsForPreview(dataUri);
        Toast.makeText(this, getString(R.string.toast_file_selected, name, rows), Toast.LENGTH_LONG).show();
    }

    private Uri importSourceUriToCache(Uri sourceUri, String displayName) {
        try (InputStream inputStream = getContentResolver().openInputStream(sourceUri)) {
            if (inputStream == null) {
                return null;
            }
            String lowerName = displayName == null ? "" : displayName.toLowerCase(Locale.ROOT);
            String mime = getMimeType(sourceUri);
            String extension;
            if (lowerName.endsWith(".xlsx") || "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet".equals(mime)) {
                extension = ".xlsx";
            } else {
                extension = ".csv";
            }
            File file = new File(getCacheDir(), IMPORTED_FILE_PREFIX + System.currentTimeMillis() + extension);
            try (FileOutputStream fos = new FileOutputStream(file, false)) {
                byte[] buffer = new byte[4096];
                int read;
                while ((read = inputStream.read(buffer)) > 0) {
                    fos.write(buffer, 0, read);
                }
            }
            return Uri.fromFile(file);
        } catch (Exception e) {
            return null;
        }
    }

    private void deleteImportedCacheFileIfOwned(Uri uri) {
        if (uri == null || !"file".equalsIgnoreCase(uri.getScheme())) {
            return;
        }
        try {
            File file = new File(uri.getPath() == null ? "" : uri.getPath());
            File cacheDir = getCacheDir();
            if (file.getAbsolutePath().startsWith(cacheDir.getAbsolutePath())
                    && file.getName().startsWith(IMPORTED_FILE_PREFIX)) {
                if (file.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                }
            }
        } catch (Exception ignored) {
        }
    }

    private int countRowsForPreview(Uri uri) {
        try {
            ParsedTable table = parseDataFile(uri);
            return table == null ? 0 : table.rows.size();
        } catch (Exception ignored) {
            return 0;
        }
    }

    private boolean isAllowedFileSelection(Uri uri, String displayName) {
        String lower = displayName == null ? "" : displayName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".csv") || lower.endsWith(".xlsx")) {
            return true;
        }
        try {
            String mime = getMimeType(uri);
            if (mime == null || mime.isEmpty() || "application/octet-stream".equals(mime)) {
                return true;
            }
            return "text/csv".equals(mime)
                    || "text/comma-separated-values".equals(mime)
                    || "application/csv".equals(mime)
                    || "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet".equals(mime)
                    || "application/vnd.ms-excel".equals(mime);
        } catch (Exception ignored) {
            return true;
        }
    }

    private String getMimeType(Uri uri) {
        try {
            String mime = getContentResolver().getType(uri);
            return mime == null ? "" : mime;
        } catch (Exception ignored) {
            return "";
        }
    }

    private String getFileName(Uri uri) {
        DocumentFile docFile = DocumentFile.fromSingleUri(this, uri);
        if (docFile != null && docFile.getName() != null) {
            return docFile.getName();
        }
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getString(cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME));
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private String normalizeHeader(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("\uFEFF", "")
                .replace('\u00A0', ' ')
                .replace("\"", "")
                .trim()
                .toLowerCase(Locale.ROOT);
    }

    private double getThresholdValue() {
        try {
            return Double.parseDouble(thresholdEditText.getText().toString().trim());
        } catch (Exception ignored) {
            return 0.0;
        }
    }

    private boolean requestSmsPermissionIfNeeded() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
            return true;
        }
        ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.SEND_SMS}, 1);
        return false;
    }

    private boolean isConsentAccepted() {
        return getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(CONSENT_ACCEPTED_KEY, false);
    }

    private void showConsentDialog() {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.consent_title))
                .setMessage(getString(R.string.consent_message))
                .setPositiveButton(getString(R.string.consent_accept), (dialog, which) -> {
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putBoolean(CONSENT_ACCEPTED_KEY, true).apply();
                    ensureConsentAndPermissionThenPreviewAndSend();
                })
                .setNegativeButton(getString(R.string.consent_cancel), null)
                .show();
    }

    private void sendSmsWithoutLengthLimit(SmsManager smsManager, String phone, String message) {
        ArrayList<String> parts = smsManager.divideMessage(message);
        if (parts.size() <= 1) {
            smsManager.sendTextMessage(phone, null, message, null, null);
            return;
        }
        smsManager.sendMultipartTextMessage(phone, null, parts, null, null);
    }

    private void handleScheduleButton() {
        if (scheduledTimeMillis > System.currentTimeMillis()) {
            String[] options = {getString(R.string.schedule_option_edit), getString(R.string.schedule_option_cancel)};
            new AlertDialog.Builder(this)
                    .setTitle(getString(R.string.schedule_exists_title))
                    .setItems(options, (dialog, which) -> {
                        if (which == 0) {
                            showSchedulePicker();
                        } else {
                            cancelExistingSchedule();
                        }
                    })
                    .show();
            return;
        }
        showSchedulePicker();
    }

    private void showSchedulePicker() {
        Calendar now = Calendar.getInstance();
        DatePickerDialog dateDialog = new DatePickerDialog(this, (view, year, month, dayOfMonth) -> {
            TimePickerDialog timeDialog = new TimePickerDialog(this, (timeView, hourOfDay, minute) -> {
                Calendar selected = Calendar.getInstance();
                selected.set(year, month, dayOfMonth, hourOfDay, minute, 0);
                selected.set(Calendar.MILLISECOND, 0);
                if (selected.getTimeInMillis() <= System.currentTimeMillis()) {
                    Toast.makeText(this, getString(R.string.toast_schedule_must_be_future), Toast.LENGTH_LONG).show();
                    return;
                }
                scheduledTimeMillis = selected.getTimeInMillis();
                saveScheduledTimeToPrefs(scheduledTimeMillis);
                scheduledTimeTextView.setText(String.format(Locale.getDefault(), "%1$td/%1$tm/%1$tY %1$tH:%1$tM", selected));
            }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true);
            timeDialog.show();
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH));
        dateDialog.show();
    }

    private void schedulePreparedBatch() {
        if (dataUri == null) {
            return;
        }
        Intent intent = new Intent(this, SmsSendReceiver.class);
        intent.putExtra("uri", dataUri.toString());
        intent.putExtra("template", messageTemplateEditText.getText().toString());
        intent.putExtra("threshold", thresholdEditText.getText().toString());

        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                this,
                SMS_SCHEDULE_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, scheduledTimeMillis, pendingIntent);
            } catch (Exception ignored) {
                try {
                    alarmManager.setExact(AlarmManager.RTC_WAKEUP, scheduledTimeMillis, pendingIntent);
                } catch (Exception e) {
                    alarmManager.set(AlarmManager.RTC_WAKEUP, scheduledTimeMillis, pendingIntent);
                }
            }
            appendToLog("SCHEDULED: " + scheduledTimeTextView.getText() + " | uri=" + dataUri);
            Toast.makeText(this, getString(R.string.toast_scheduled), Toast.LENGTH_LONG).show();
        }
    }

    private void cancelExistingSchedule() {
        Intent intent = new Intent(this, SmsSendReceiver.class);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                this,
                SMS_SCHEDULE_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            alarmManager.cancel(pendingIntent);
        }
        pendingIntent.cancel();
        scheduledTimeMillis = -1L;
        saveScheduledTimeToPrefs(-1L);
        scheduledTimeTextView.setText(getString(R.string.schedule_not_set));
        appendToLog("SCHEDULE CANCELED");
        Toast.makeText(this, getString(R.string.toast_schedule_canceled), Toast.LENGTH_LONG).show();
    }

    private void loadScheduledTimeFromPrefs() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        scheduledTimeMillis = prefs.getLong(SCHEDULED_TIME_KEY, -1L);
        if (scheduledTimeMillis > System.currentTimeMillis()) {
            Calendar selected = Calendar.getInstance();
            selected.setTimeInMillis(scheduledTimeMillis);
            scheduledTimeTextView.setText(String.format(Locale.getDefault(), "%1$td/%1$tm/%1$tY %1$tH:%1$tM", selected));
            return;
        }
        scheduledTimeMillis = -1L;
        saveScheduledTimeToPrefs(-1L);
        scheduledTimeTextView.setText(getString(R.string.schedule_not_set));
    }

    private void saveScheduledTimeToPrefs(long timeMillis) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putLong(SCHEDULED_TIME_KEY, timeMillis).apply();
    }

    private void showLogDialog() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        int sent = prefs.getInt(SENT_TOTAL_KEY, 0);
        int failed = prefs.getInt(FAILED_TOTAL_KEY, 0);
        String log = prefs.getString(LOG_KEY, "");
        String message = getString(R.string.log_title) + "\n"
                + getString(R.string.log_sent_total, sent) + "\n"
                + getString(R.string.log_failed_total, failed) + "\n\n"
                + (log == null || log.isEmpty() ? getString(R.string.log_empty) : log);

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.log_button))
                .setMessage(message)
                .setNeutralButton(getString(R.string.reset_button), (dialog, which) -> resetLog())
                .setPositiveButton(getString(R.string.dialog_ok), null)
                .show();
    }

    private void resetLog() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putString(LOG_KEY, "")
                .putInt(SENT_TOTAL_KEY, 0)
                .putInt(FAILED_TOTAL_KEY, 0)
                .apply();
        Toast.makeText(this, getString(R.string.toast_log_reset), Toast.LENGTH_SHORT).show();
    }

    private void incrementCounters(int sent, int failed) {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        int oldSent = prefs.getInt(SENT_TOTAL_KEY, 0);
        int oldFailed = prefs.getInt(FAILED_TOTAL_KEY, 0);
        prefs.edit().putInt(SENT_TOTAL_KEY, oldSent + sent).putInt(FAILED_TOTAL_KEY, oldFailed + failed).apply();
    }

    private void appendToLog(String line) {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String oldLog = prefs.getString(LOG_KEY, "");
        String next = line + "\n" + (oldLog == null ? "" : oldLog);
        if (next.length() > LOG_MAX_CHARS) {
            next = next.substring(0, LOG_MAX_CHARS);
        }
        prefs.edit().putString(LOG_KEY, next).apply();
    }

    private String truncateForLog(String text) {
        return text.length() <= 60 ? text : text.substring(0, 60) + "...";
    }

    private void showTemplatesDialog() {
        ArrayList<String> templates = getSavedTemplates();
        if (templates.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle(getString(R.string.templates_button))
                    .setMessage(getString(R.string.templates_empty))
                    .setNeutralButton(getString(R.string.clear_button), (dialog, which) -> clearTemplates())
                    .setPositiveButton(getString(R.string.dialog_ok), null)
                    .show();
            return;
        }
        String[] items = templates.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.templates_button))
                .setItems(items, (dialog, which) -> messageTemplateEditText.setText(items[which]))
                .setNeutralButton(getString(R.string.clear_button), (dialog, which) -> clearTemplates())
                .setPositiveButton(getString(R.string.dialog_ok), null)
                .show();
    }

    private void clearTemplates() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putString(TEMPLATE_HISTORY_KEY, "").apply();
        Toast.makeText(this, getString(R.string.toast_templates_cleared), Toast.LENGTH_SHORT).show();
    }

    private void saveTemplateIfNeeded(String template) {
        String normalized = template.trim();
        if (normalized.isEmpty()) {
            return;
        }
        ArrayList<String> templates = getSavedTemplates();
        templates.remove(normalized);
        templates.add(0, normalized);
        if (templates.size() > TEMPLATE_LIMIT) {
            templates = new ArrayList<>(templates.subList(0, TEMPLATE_LIMIT));
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < templates.size(); i++) {
            if (i > 0) {
                builder.append("\n<<<T>>>\n");
            }
            builder.append(templates.get(i));
        }
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putString(TEMPLATE_HISTORY_KEY, builder.toString()).apply();
    }

    private ArrayList<String> getSavedTemplates() {
        String raw = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(TEMPLATE_HISTORY_KEY, "");
        ArrayList<String> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        String[] parts = raw.split("\n<<<T>>>\n");
        Set<String> seen = new HashSet<>();
        for (String p : parts) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty() && !seen.contains(trimmed)) {
                seen.add(trimmed);
                out.add(trimmed);
            }
        }
        return out;
    }

    private static class ParsedTable {
        final List<Map<String, String>> rows = new ArrayList<>();
        String firstHeaderKey = "";
    }

    private static class MessageItem {
        final String phone;
        final String messageText;

        MessageItem(String phone, String messageText) {
            this.phone = phone;
            this.messageText = messageText;
        }
    }

    private static class PreparedBatch {
        int totalRows;
        final List<MessageItem> messages = new ArrayList<>();
        int skippedEmptyCells;
        int skippedMissingPhone;
        int skippedByThreshold;
    }

    private static class SendRuntimeStats {
        int sent;
        int failed;
    }
}
