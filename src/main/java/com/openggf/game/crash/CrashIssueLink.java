package com.openggf.game.crash;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Builds the query that opens {@code .github/ISSUE_TEMPLATE/crash.yml} with the report filled in.
 * The address is {@code openggf.com/report}, which the website redirects to the current issue
 * tracker with the query intact, so a shipped build keeps working if the tracker moves. Nothing is
 * sent: the player reads the form in their browser and submits it themselves, and
 * attaches the saved report file by hand because a link cannot carry a file.
 *
 * <p>Field names here must match the form's {@code id}s.
 */
public final class CrashIssueLink {
    /** The report address, written as {@link com.openggf.util.ExternalBrowser} expects (no scheme). */
    public static final String FORM = "openggf.com/report";
    public static final String TEMPLATE = "crash.yml";
    /**
     * Issue trackers reject request lines of about 8 KB; this leaves room for the address and headers.
     * The trace is shortened until the encoded query fits.
     */
    static final int MAX_QUERY_LENGTH = 6000;
    private static final int[] FRAME_STEPS = {12, 8, 5, 3, 1, 0};

    private CrashIssueLink() { }

    /** The encoded query, without the leading {@code ?}, no longer than {@link #MAX_QUERY_LENGTH}. */
    public static String query(CrashReport report, String reportFileName) {
        String query = "";
        for (int frames : FRAME_STEPS) {
            query = encode(fields(report, reportFileName, report.shortTrace(frames)));
            if (query.length() <= MAX_QUERY_LENGTH) return query;
        }
        // A long mod list can exceed the limit even with no trace. Keep the exception
        // and report filename in preference to facts already in the attached report.
        var fields = fields(report, reportFileName, "");
        for (String key : List.of("session", "version", "report-file", "title")) {
            if (encode(fields).length() <= MAX_QUERY_LENGTH - 512) break;
            fields.remove(key);
        }
        String trace = report.shortTrace(0);
        fields.put("error", trace);
        query = encode(fields);
        while (query.length() > MAX_QUERY_LENGTH) {
            // Shorten only the original text. Repeatedly cutting the suffix can stall.
            trace = trace.substring(0, trace.length() - (trace.length() + 3) / 4);
            fields.put("error", trace + "\n... (shortened; see the attached report)");
            query = encode(fields);
        }
        return query;
    }

    /** The whole address, for copying when no browser could be started. */
    public static String address(CrashReport report, String reportFileName) {
        return "https://" + FORM + "?" + query(report, reportFileName);
    }

    /**
     * A short address for the page's QR code: the form, the template and a title naming the
     * exception type and where it was thrown, then the build facts when they fit. A phone
     * cannot read a long code off the screen, and the full trace is in the saved report.
     * Ordered from fullest to barest; {@link CrashQrCode} uses the first that fits.
     */
    static List<String> shortAddresses(CrashReport report) {
        String base = "https://" + FORM + "?template=" + component(TEMPLATE);
        String title = "&title=" + component("[Crash] " + errorType(report) + " at " + report.where());
        String version = "&version=" + component(CrashReport.lines(report.buildFacts()));
        return List.of(base + title + version, base + title, base);
    }

    private static String errorType(CrashReport report) {
        String line = firstLine(report.error());
        int colon = line.indexOf(':');
        return colon < 0 ? line : line.substring(0, colon);
    }

    static Map<String, String> fields(CrashReport report, String reportFileName, String trace) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("template", TEMPLATE);
        fields.put("title", "[Crash] " + report.redact(firstLine(report.error())) + " at " + report.where());
        fields.put("version", CrashReport.lines(report.buildFacts()));
        fields.put("session", CrashReport.lines(report.sessionFacts()));
        fields.put("error", trace);
        if (reportFileName != null && !reportFileName.isBlank()) fields.put("report-file", reportFileName);
        return fields;
    }

    private static String firstLine(String text) {
        int newline = text.indexOf('\n');
        String line = newline < 0 ? text : text.substring(0, newline);
        return line.length() > 120 ? line.substring(0, 117) + "..." : line;
    }

    private static String encode(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(e -> component(e.getKey()) + "=" + component(e.getValue()))
                .collect(Collectors.joining("&"));
    }

    /** Percent-encodes a query component; spaces become {@code %20}, which every opener passes intact. */
    static String component(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
