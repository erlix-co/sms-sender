package com.example.sms_sender;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.telephony.SmsManager;

import androidx.core.content.ContextCompat;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class SmsSendReceiver extends BroadcastReceiver {
    private static final String PREFS_NAME = "sms_sender_prefs";
    private static final String LOG_KEY = "delivery_log";
    private static final String SENT_TOTAL_KEY = "sent_total";
    private static final String FAILED_TOTAL_KEY = "failed_total";
    private static final String SCHEDULED_TIME_KEY = "scheduled_time_millis";
    private static final int LOG_MAX_CHARS = 7000;
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\\[(.+?)]");
    private static final String IMPORTED_FILE_PREFIX = "selected_input_";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        String uriString = intent.getStringExtra("uri");
        String template = intent.getStringExtra("template");
        String thresholdStr = intent.getStringExtra("threshold");

        double threshold = 0.0;
        try {
            threshold = Double.parseDouble(thresholdStr == null ? "" : thresholdStr.trim());
        } catch (Exception ignored) {
        }

        int sent = 0;
        int failed = 0;
        try {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
                appendToLog(context, "FAIL: scheduled run has no SEND_SMS permission");
                clearScheduledState(context);
                return;
            }
            ParsedTable table = parseData(context, uriString);
            if (table == null || table.rows.isEmpty()) {
                appendToLog(context, "FAIL: scheduled run cannot parse source");
                return;
            }
            SmsManager smsManager = SmsManager.getDefault();
            for (HashMap<String, String> row : table.rows) {
                if (hasAnyEmptyCell(row)) {
                    appendToLog(context, "SKIP EMPTY CELL: " + getFirstColumnValue(row, table.firstHeaderKey));
                    continue;
                }
                String phone = getPhoneValue(row);
                if (phone.isEmpty()) {
                    continue;
                }
                if (!passesThreshold(row, threshold)) {
                    continue;
                }
                String message = applyTemplate(template == null ? "" : template, row);
                try {
                    sendSmsWithoutLengthLimit(smsManager, phone, message);
                    sent++;
                    appendToLog(context, "OK: " + phone + " | " + truncateForLog(message));
                } catch (Exception e) {
                    failed++;
                    appendToLog(context, "FAIL: " + phone + " | " + e.getMessage());
                }
            }
        } catch (Exception e) {
            appendToLog(context, "FAIL: scheduled run exception | " + e.getMessage());
        }
        deleteImportedCacheFileIfOwned(context, uriString);
        incrementCounters(context, sent, failed);
        clearScheduledState(context);
        appendToLog(context, "SUMMARY (SCHEDULED): sent=" + sent + ", failed=" + failed);
    }

    private void sendSmsWithoutLengthLimit(SmsManager smsManager, String phone, String message) {
        ArrayList<String> parts = smsManager.divideMessage(message);
        if (parts.size() <= 1) {
            smsManager.sendTextMessage(phone, null, message, null, null);
            return;
        }
        smsManager.sendMultipartTextMessage(phone, null, parts, null, null);
    }

    private ParsedTable parseData(Context context, String uriString) throws Exception {
        if (uriString == null || uriString.isEmpty()) {
            return null;
        }
        Uri uri = Uri.parse(uriString);
        String name = getFileName(context, uri).toLowerCase(Locale.ROOT);
        if (name.endsWith(".xlsx")) {
            return parseXlsx(context, uri);
        }
        if (name.endsWith(".csv")) {
            return parseCsv(context, uri);
        }
        String mime = getMimeType(context, uri);
        if ("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet".equals(mime)) {
            return parseXlsx(context, uri);
        }
        if ("text/csv".equals(mime)
                || "text/comma-separated-values".equals(mime)
                || "application/csv".equals(mime)
                || "application/vnd.ms-excel".equals(mime)) {
            return parseCsv(context, uri);
        }
        try {
            ParsedTable xlsx = parseXlsx(context, uri);
            if (xlsx != null) {
                return xlsx;
            }
        } catch (Exception ignored) {
        }
        try {
            ParsedTable csv = parseCsv(context, uri);
            if (csv != null) {
                return csv;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private ParsedTable parseCsv(Context context, Uri uri) throws Exception {
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
            if (inputStream == null) {
                return null;
            }
            return parseDelimitedText(decodeCsvBytes(readAllBytes(inputStream)));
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
            HashMap<String, String> mapped = buildRowMap(headers, cols);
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
        for (HashMap<String, String> row : table.rows) {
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

    private ParsedTable parseXlsx(Context context, Uri uri) throws Exception {
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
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

    private HashMap<String, String> buildRowMap(List<String> headers, List<String> cols) {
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

    private boolean hasAnyEmptyCell(HashMap<String, String> row) {
        for (String value : row.values()) {
            if (value == null || value.trim().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private String getFirstColumnValue(HashMap<String, String> row, String firstHeaderKey) {
        if (firstHeaderKey != null && !firstHeaderKey.isEmpty()) {
            String value = row.get(firstHeaderKey);
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "(empty)";
    }

    private boolean passesThreshold(HashMap<String, String> row, double threshold) {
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

    private String applyTemplate(String template, HashMap<String, String> row) {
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

    private String getByAliases(HashMap<String, String> row, String... aliases) {
        for (String alias : aliases) {
            String value = row.get(normalizeHeader(alias));
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "";
    }

    private String getPhoneValue(HashMap<String, String> row) {
        return normalizePhoneNumber(getByAliases(row, "טלפון", "פלאפון", "נייד", "phone", "mobile", "cell", "tel"));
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

    private String getFileName(Context context, Uri uri) {
        if ("file".equalsIgnoreCase(uri.getScheme())) {
            String path = uri.getPath();
            if (path != null) {
                int idx = path.lastIndexOf('/');
                if (idx >= 0 && idx + 1 < path.length()) {
                    return path.substring(idx + 1);
                }
                return path;
            }
        }
        try (android.database.Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getString(cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME));
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private String getMimeType(Context context, Uri uri) {
        try {
            String mime = context.getContentResolver().getType(uri);
            return mime == null ? "" : mime;
        } catch (Exception ignored) {
            return "";
        }
    }

    private void incrementCounters(Context context, int sent, int failed) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        int oldSent = prefs.getInt(SENT_TOTAL_KEY, 0);
        int oldFailed = prefs.getInt(FAILED_TOTAL_KEY, 0);
        prefs.edit()
                .putInt(SENT_TOTAL_KEY, oldSent + sent)
                .putInt(FAILED_TOTAL_KEY, oldFailed + failed)
                .apply();
    }

    private void appendToLog(Context context, String line) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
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

    private void clearScheduledState(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putLong(SCHEDULED_TIME_KEY, -1L).apply();
    }

    private void deleteImportedCacheFileIfOwned(Context context, String uriString) {
        if (uriString == null || uriString.isEmpty()) {
            return;
        }
        try {
            Uri uri = Uri.parse(uriString);
            if (!"file".equalsIgnoreCase(uri.getScheme())) {
                return;
            }
            File file = new File(uri.getPath() == null ? "" : uri.getPath());
            File cacheDir = context.getCacheDir();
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

    private String normalizeHeader(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("\uFEFF", "")
                .replace('\u00A0', ' ')
                .toLowerCase(Locale.ROOT)
                .replace("\"", "")
                .trim();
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

    private static class ParsedTable {
        final List<HashMap<String, String>> rows = new ArrayList<>();
        String firstHeaderKey = "";
    }
}
