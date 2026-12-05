package com.onknight.mercury;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * A small MMS PDU encoder/decoder (OMA MMS encapsulation over WAP/WSP encoding).
 *
 * Android sends and downloads MMS for us (SmsManager), but only as raw PDU bytes, so the
 * default SMS app has to build the outgoing PDU and read the incoming one itself.
 * This covers what Mercury needs: one-to-one picture messages with optional text.
 */
public final class MmsPdu {

    private MmsPdu() { }

    // Message types (X-Mms-Message-Type values)
    public static final int TYPE_SEND_REQ = 0x80;
    public static final int TYPE_NOTIFICATION_IND = 0x82;
    public static final int TYPE_NOTIFYRESP_IND = 0x83;
    public static final int TYPE_RETRIEVE_CONF = 0x84;

    // Header field codes (already with the high bit set)
    private static final int H_CONTENT_LOCATION = 0x83;
    private static final int H_CONTENT_TYPE = 0x84;
    private static final int H_FROM = 0x89;
    private static final int H_MESSAGE_CLASS = 0x8A;
    private static final int H_MESSAGE_ID = 0x8B;
    private static final int H_MESSAGE_TYPE = 0x8C;
    private static final int H_MMS_VERSION = 0x8D;
    private static final int H_STATUS = 0x95;
    private static final int H_SUBJECT = 0x96;
    private static final int H_TO = 0x97;
    private static final int H_TRANSACTION_ID = 0x98;

    private static final int MMS_VERSION_1_2 = 0x92;

    /** One part of a multipart message: a picture, a text, or the SMIL layout. */
    public static class Part {
        public String contentType;
        public String name;      // Content-Location / file name
        public String contentId; // without < >
        public byte[] data;

        public Part(String contentType, String name, byte[] data) {
            this.contentType = contentType;
            this.name = name;
            this.contentId = name;
            this.data = data;
        }

        public boolean isText()  { return contentType != null && contentType.startsWith("text/plain"); }
        public boolean isImage() { return contentType != null && contentType.startsWith("image/"); }
        public boolean isSmil()  { return "application/smil".equalsIgnoreCase(contentType); }

        public String text() { return new String(data, StandardCharsets.UTF_8); }
    }

    /** What we need from an incoming PDU. */
    public static class Parsed {
        public int messageType = -1;
        public String transactionId;
        public String contentLocation;
        public String from;
        public String subject;
        public String messageId;
        public String contentType;
        public final List<Part> parts = new ArrayList<>();
    }

    // ==================================================================
    // Encoding
    // ==================================================================

    /** Builds an m-send-req for one recipient with the given parts (SMIL is added for you). */
    public static byte[] encodeSendReq(String to, String transactionId, List<Part> parts) {
        // A SMIL layout makes the message show up properly on iPhones and older phones.
        StringBuilder smil = new StringBuilder("<smil><head><layout><root-layout/>"
                + "<region id=\"Image\" top=\"0\" left=\"0\" height=\"80%\" width=\"100%\" fit=\"meet\"/>"
                + "<region id=\"Text\" top=\"80%\" left=\"0\" height=\"20%\" width=\"100%\" fit=\"scroll\"/>"
                + "</layout></head><body><par dur=\"5000ms\">");
        for (Part p : parts) {
            if (p.isImage()) smil.append("<img src=\"").append(p.name).append("\" region=\"Image\"/>");
            else if (p.isText()) smil.append("<text src=\"").append(p.name).append("\" region=\"Text\"/>");
        }
        smil.append("</par></body></smil>");
        List<Part> all = new ArrayList<>();
        Part sp = new Part("application/smil", "smil.xml", smil.toString().getBytes(StandardCharsets.UTF_8));
        sp.contentId = "smil";
        all.add(sp);
        all.addAll(parts);

        Out o = new Out();
        o.octet(H_MESSAGE_TYPE); o.octet(TYPE_SEND_REQ);
        o.octet(H_TRANSACTION_ID); o.text(transactionId);
        o.octet(H_MMS_VERSION); o.octet(MMS_VERSION_1_2);
        o.octet(H_FROM); o.octet(0x01); o.octet(0x81); // length 1, insert-address-token
        o.octet(H_TO); o.text(formatAddress(to));
        o.octet(H_MESSAGE_CLASS); o.octet(0x80); // personal

        // Content-Type must be the last header: multipart/related; type=application/smil; start=<smil>
        Out ct = new Out();
        ct.octet(0xB3); // application/vnd.wap.multipart.related
        ct.octet(0x89); ct.text("application/smil"); // Type parameter
        ct.octet(0x8A); ct.text("<smil>");           // Start parameter
        o.octet(H_CONTENT_TYPE); o.valueLength(ct.size()); o.bytes(ct.toBytes());

        // Body: uintvar count, then each part
        o.uintvar(all.size());
        for (Part p : all) {
            Out h = new Out();
            encodePartContentType(h, p.contentType);
            h.octet(0xC0); h.text("<" + p.contentId + ">"); // Content-ID
            h.octet(0x8E); h.text(p.name);                  // Content-Location
            byte[] hb = h.toBytes();
            o.uintvar(hb.length);
            o.uintvar(p.data.length);
            o.bytes(hb);
            o.bytes(p.data);
        }
        return o.toBytes();
    }

    /** m-notifyresp-ind: tells the carrier we retrieved the message (stops it being re-sent). */
    public static byte[] encodeNotifyResp(String transactionId) {
        Out o = new Out();
        o.octet(H_MESSAGE_TYPE); o.octet(TYPE_NOTIFYRESP_IND);
        o.octet(H_TRANSACTION_ID); o.text(transactionId == null ? "" : transactionId);
        o.octet(H_MMS_VERSION); o.octet(MMS_VERSION_1_2);
        o.octet(H_STATUS); o.octet(0x81); // retrieved
        return o.toBytes();
    }

    private static String formatAddress(String number) {
        String a = number.trim();
        if (a.contains("@")) return a; // email address
        return ContactUtils.plusDigits(a) + "/TYPE=PLMN";
    }

    private static void encodePartContentType(Out h, String ct) {
        String lower = ct.toLowerCase();
        if (lower.startsWith("text/plain")) {
            // Value-length, text/plain, charset=utf-8
            h.octet(0x03); h.octet(0x83); h.octet(0x81); h.octet(0xEA);
            return;
        }
        int wk = wellKnownId(lower);
        if (wk >= 0) h.octet(0x80 | wk);
        else h.text(ct);
    }

    // ==================================================================
    // Decoding
    // ==================================================================

    public static Parsed parse(byte[] pdu) {
        Parsed r = new Parsed();
        In in = new In(pdu);
        // Headers
        while (in.has()) {
            int b = in.peek();
            if (b >= 0x80) {
                in.next();
                if (b == H_CONTENT_TYPE) {
                    r.contentType = readContentType(in);
                    break; // body follows
                }
                switch (b) {
                    case H_MESSAGE_TYPE: r.messageType = in.next(); break;
                    case H_TRANSACTION_ID: r.transactionId = in.textString(); break;
                    case H_CONTENT_LOCATION: r.contentLocation = in.textString(); break;
                    case H_MESSAGE_ID: r.messageId = in.textString(); break;
                    case H_SUBJECT: r.subject = readEncodedString(in); break;
                    case H_FROM: r.from = readFrom(in); break;
                    default: in.skipValue(); break;
                }
            } else if (b >= 32 && b < 127) {
                in.textString(); // application header name
                in.textString(); // its value
            } else {
                in.next(); // unexpected byte; move on
            }
        }
        // Body (retrieve-conf only)
        if (r.messageType == TYPE_RETRIEVE_CONF && in.has()) {
            String ct = r.contentType == null ? "" : r.contentType.toLowerCase();
            if (ct.contains("multipart")) {
                long n = in.uintvar();
                for (long i = 0; i < n && in.has(); i++) {
                    int headersLen = (int) in.uintvar();
                    int dataLen = (int) in.uintvar();
                    int headersEnd = in.pos + headersLen;
                    In hin = new In(in.buf, in.pos, headersEnd);
                    Part p = new Part(readContentType(hin), null, null);
                    while (hin.has()) {
                        int hb = hin.next();
                        if (hb == 0xC0) p.contentId = stripBrackets(hin.textString());
                        else if (hb == 0x8E) p.name = hin.textString();
                        else if (hb >= 0x80) hin.skipValue();
                        else { hin.pos--; hin.textString(); hin.textString(); }
                    }
                    in.pos = headersEnd;
                    p.data = in.take(dataLen);
                    if (p.name == null) p.name = p.contentId != null ? p.contentId : "part" + i;
                    r.parts.add(p);
                }
            } else {
                // A single-part message (plain text or one picture)
                r.parts.add(new Part(r.contentType, "part0", in.take(in.end - in.pos)));
            }
        }
        return r;
    }

    private static String stripBrackets(String s) {
        if (s == null) return null;
        if (s.startsWith("<") && s.endsWith(">") && s.length() >= 2) return s.substring(1, s.length() - 1);
        return s;
    }

    /** From: value-length, then 0x80 + address, or 0x81 (insert-address-token). */
    private static String readFrom(In in) {
        int len = in.valueLength();
        int end = in.pos + len;
        String addr = null;
        if (len > 0 && in.next() == 0x80 && in.pos < end) {
            In sub = new In(in.buf, in.pos, end);
            addr = readEncodedString(sub);
        }
        in.pos = end;
        if (addr != null) {
            int slash = addr.indexOf("/TYPE");
            if (slash > 0) addr = addr.substring(0, slash);
        }
        return addr;
    }

    /** Encoded-string-value: plain text, or value-length + charset + text. */
    private static String readEncodedString(In in) {
        int b = in.peek();
        if (b < 31 || b == 31) {
            int len = in.valueLength();
            int end = in.pos + len;
            In sub = new In(in.buf, in.pos, end);
            sub.readInteger(); // charset (we decode as UTF-8, which also covers ASCII)
            String s = sub.textString();
            in.pos = end;
            return s;
        }
        return in.textString();
    }

    /** Content-Type value: short id, text, or value-length + media + parameters. */
    private static String readContentType(In in) {
        if (!in.has()) return "application/octet-stream";
        int b = in.peek();
        if (b >= 0x80) {
            in.next();
            return wellKnownName(b & 0x7F);
        }
        if (b >= 32) return in.textString();
        int len = in.valueLength();
        int end = in.pos + len;
        String media;
        int m = in.peek();
        if (m >= 0x80) {
            in.next();
            media = wellKnownName(m & 0x7F);
        } else if (m >= 32) {
            media = in.textString();
        } else {
            media = "application/octet-stream";
        }
        in.pos = end; // parameters ignored
        return media;
    }

    // Well-known content types (WAP-230 WSP assigned numbers), the ones that matter for MMS.
    private static final String[] WELL_KNOWN = new String[0x45];
    static {
        WELL_KNOWN[0x00] = "*/*";
        WELL_KNOWN[0x01] = "text/*";
        WELL_KNOWN[0x02] = "text/html";
        WELL_KNOWN[0x03] = "text/plain";
        WELL_KNOWN[0x06] = "text/x-vcalendar";
        WELL_KNOWN[0x07] = "text/x-vcard";
        WELL_KNOWN[0x1C] = "image/*";
        WELL_KNOWN[0x1D] = "image/gif";
        WELL_KNOWN[0x1E] = "image/jpeg";
        WELL_KNOWN[0x1F] = "image/tiff";
        WELL_KNOWN[0x20] = "image/png";
        WELL_KNOWN[0x21] = "image/vnd.wap.wbmp";
        WELL_KNOWN[0x22] = "application/vnd.wap.multipart.*";
        WELL_KNOWN[0x23] = "application/vnd.wap.multipart.mixed";
        WELL_KNOWN[0x26] = "application/vnd.wap.multipart.alternative";
        WELL_KNOWN[0x33] = "application/vnd.wap.multipart.related";
    }

    private static String wellKnownName(int id) {
        if (id >= 0 && id < WELL_KNOWN.length && WELL_KNOWN[id] != null) return WELL_KNOWN[id];
        return "application/octet-stream";
    }

    private static int wellKnownId(String type) {
        for (int i = 0; i < WELL_KNOWN.length; i++) {
            if (type.equals(WELL_KNOWN[i])) return i;
        }
        return -1;
    }

    // ==================================================================
    // Byte helpers
    // ==================================================================

    private static final class Out {
        private final ByteArrayOutputStream b = new ByteArrayOutputStream();
        void octet(int v) { b.write(v & 0xFF); }
        void bytes(byte[] d) { b.write(d, 0, d.length); }
        int size() { return b.size(); }
        byte[] toBytes() { return b.toByteArray(); }

        /** Null-terminated text, with a quote byte if it starts with a high character. */
        void text(String s) {
            byte[] d = s.getBytes(StandardCharsets.UTF_8);
            if (d.length > 0 && (d[0] & 0xFF) >= 0x80) octet(0x7F);
            bytes(d);
            octet(0);
        }

        void uintvar(long v) {
            int[] tmp = new int[5];
            int n = 0;
            do {
                tmp[n++] = (int) (v & 0x7F);
                v >>>= 7;
            } while (v != 0 && n < 5);
            for (int i = n - 1; i >= 0; i--) octet(i > 0 ? (tmp[i] | 0x80) : tmp[i]);
        }

        void valueLength(int len) {
            if (len < 31) octet(len);
            else { octet(31); uintvar(len); }
        }
    }

    private static final class In {
        final byte[] buf;
        int pos;
        final int end;

        In(byte[] b) { this(b, 0, b.length); }
        In(byte[] b, int start, int end) { this.buf = b; this.pos = start; this.end = Math.min(end, b.length); }

        boolean has() { return pos < end; }
        int peek() { return buf[pos] & 0xFF; }
        int next() { return has() ? (buf[pos++] & 0xFF) : 0; }

        byte[] take(int n) {
            n = Math.max(0, Math.min(n, end - pos));
            byte[] d = new byte[n];
            System.arraycopy(buf, pos, d, 0, n);
            pos += n;
            return d;
        }

        long uintvar() {
            long v = 0;
            for (int i = 0; i < 5 && has(); i++) {
                int b = next();
                v = (v << 7) | (b & 0x7F);
                if ((b & 0x80) == 0) break;
            }
            return v;
        }

        int valueLength() {
            int b = next();
            if (b < 31) return b;
            if (b == 31) return (int) uintvar();
            pos--; // not a length
            return 0;
        }

        String textString() {
            if (has() && (peek() == 0x7F || peek() == '"')) next();
            int start = pos;
            while (has() && buf[pos] != 0) pos++;
            String s = new String(buf, start, pos - start, StandardCharsets.UTF_8);
            if (has()) pos++; // skip the null
            return s;
        }

        /** Short-integer or long-integer. */
        long readInteger() {
            int b = peek();
            if (b >= 0x80) { next(); return b & 0x7F; }
            int len = next();
            long v = 0;
            for (int i = 0; i < len && has(); i++) v = (v << 8) | next();
            return v;
        }

        /** Skips any well-formed header value. */
        void skipValue() {
            if (!has()) return;
            int b = peek();
            if (b < 31) { next(); pos += b; }
            else if (b == 31) { next(); int len = (int) uintvar(); pos += len; }
            else if (b < 128) textString();
            else next();
            if (pos > end) pos = end;
        }
    }
}
