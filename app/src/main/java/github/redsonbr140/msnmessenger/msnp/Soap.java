package github.redsonbr140.msnmessenger.msnp;

import github.redsonbr140.msnmessenger.core.StrictHostNames;

import org.w3c.dom.Element;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import javax.net.ssl.HttpsURLConnection;

/** The web services that accompany MSNP: sign-in tickets, address book, memberships, profile and offline messages. Blocking. */
final class Soap {
    static final class Fault extends IOException {
        final String code;
        Fault(String code, String message) { super(message); this.code = code; }
    }

    static final class Ticket {
        final String token, secret;
        Ticket(String token, String secret) { this.token = token; this.secret = secret; }
    }

    private static final String LOGIN = "https://relay.ugnet.xyz/RST2.srf", STORAGE = "https://relay.ugnet.xyz/storageservice/SchematizedStore.asmx",
            ADDRESS_BOOK = "https://api.ctsrv.xyz/abservice/abservice.asmx", SHARING = "https://api.ctsrv.xyz/abservice/SharingService.asmx",
            OFFLINE_READ = "https://www.ctsrv.xyz/rsi/rsi.asmx", OFFLINE_SEND = "https://www.ctsrv.xyz/OimWS/oim.asmx";
    private static final String PICTURES = "https://relay.ugnet.xyz/avatar/";
    private static final String NS_AB = "http://www.msn.com/webservices/AddressBook", NS_STORAGE = "http://www.msn.com/webservices/storage/w10",
            NS_OIM = "http://www.hotmail.msn.com/ws/2004/09/oim/rsi", NS_OIM_SEND = "http://messenger.live.com/ws/2006/09/oim/";
    private static final String APP_ID = "CFE80F9D-180F-4399-82AB-413F33A1FA11", NO_ID = "00000000-0000-0000-0000-000000000000";
    private static final int MAX_RESPONSE = 8 * 1024 * 1024;

    private final Tls tls;
    /** "t=..." ticket, set after sign-in. */
    volatile String token;

    Soap(Tls tls) { this.tls = tls; }

    // --- Sign-in -------------------------------------------------------------------------------------------------

    /** Throws Fault with code FailedAuthentication when the address or password is wrong. */
    Ticket signIn(String email, String password) throws IOException {
        String now = date(0), later = date(20 * 60000);
        String body = "<s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\""
                + " xmlns:wsse=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd\""
                + " xmlns:wsp=\"http://schemas.xmlsoap.org/ws/2004/09/policy\""
                + " xmlns:wsu=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd\""
                + " xmlns:wsa=\"http://www.w3.org/2005/08/addressing\" xmlns:wst=\"http://schemas.xmlsoap.org/ws/2005/02/trust\">"
                + "<s:Header><wsa:Action s:mustUnderstand=\"1\">http://schemas.xmlsoap.org/ws/2005/02/trust/RST/Issue</wsa:Action>"
                + "<wsa:To s:mustUnderstand=\"1\">" + LOGIN + "</wsa:To><wsa:MessageID>" + System.currentTimeMillis() / 1000 + "</wsa:MessageID>"
                + "<ps:AuthInfo xmlns:ps=\"http://schemas.microsoft.com/Passport/SoapServices/PPCRL\" Id=\"PPAuthInfo\">"
                + "<ps:HostingApp>{7108E71A-9926-4FCB-BCC9-9A9D3F32E423}</ps:HostingApp><ps:BinaryVersion>5</ps:BinaryVersion>"
                + "<ps:UIVersion>1</ps:UIVersion><ps:Cookies/><ps:RequestParams>AQAAAAIAAABsYwQAAAAxMDMz</ps:RequestParams></ps:AuthInfo>"
                + "<wsse:Security><wsse:UsernameToken wsu:Id=\"user\"><wsse:Username>" + Codec.xml(email) + "</wsse:Username><wsse:Password>"
                + Codec.xml(password) + "</wsse:Password></wsse:UsernameToken><wsu:Timestamp Id=\"Timestamp\"><wsu:Created>" + now
                + "</wsu:Created><wsu:Expires>" + later + "</wsu:Expires></wsu:Timestamp></wsse:Security></s:Header><s:Body>"
                + "<ps:RequestMultipleSecurityTokens xmlns:ps=\"http://schemas.microsoft.com/Passport/SoapServices/PPCRL\" Id=\"RSTS\">"
                + ticketRequest(0, "http://Passport.NET/tb", null) + ticketRequest(1, "messengerclear.live.com", "MBI_KEY_OLD")
                + "</ps:RequestMultipleSecurityTokens></s:Body></s:Envelope>";
        Element reply = post(LOGIN, "application/soap+xml; charset=utf-8", null, body);
        for (Element r : Xml.all(reply, "RequestSecurityTokenResponse")) {
            String secret = Xml.text(r, "BinarySecret"), ticket = Xml.text(r, "BinarySecurityToken");
            if ("messengerclear.live.com".equals(trim(Xml.text(r, "Address"))) && ticket != null && secret != null) {
                return new Ticket(ticket.trim(), secret.trim());
            }
        }
        throw new IOException("No sign-in ticket in reply");
    }

    private static String ticketRequest(int n, String address, String policy) {
        return "<wst:RequestSecurityToken Id=\"RST" + n + "\"><wst:RequestType>http://schemas.xmlsoap.org/ws/2005/02/trust/Issue</wst:RequestType>"
                + "<wsp:AppliesTo><wsa:EndpointReference><wsa:Address>" + address + "</wsa:Address></wsa:EndpointReference></wsp:AppliesTo>"
                + (policy == null ? "" : "<wsp:PolicyReference URI=\"" + policy + "\"/>") + "</wst:RequestSecurityToken>";
    }

    // --- Address book and memberships ----------------------------------------------------------------------------

    Element memberships() throws IOException {
        return sharing("FindMembership", "Initial", "<serviceFilter><Types><ServiceType>Messenger</ServiceType></Types></serviceFilter>");
    }

    Element addressBook() throws IOException {
        return addressBook("ABFindAll", "Initial", "<abView>Full</abView><deltasOnly>false</deltasOnly><lastChange>0001-01-01T00:00:00.0000000-08:00</lastChange>");
    }

    /** Returns the new contact's id. */
    String addContact(String email) throws IOException {
        return Xml.text(addressBook("ABContactAdd", "ContactSave", "<contacts><Contact xmlns=\"" + NS_AB + "\"><contactInfo><passportName>" + Codec.xml(email)
                + "</passportName><isMessengerUser>true</isMessengerUser></contactInfo></Contact></contacts>"
                + "<options><EnableAllowListManagement>true</EnableAllowListManagement></options>"), "guid");
    }

    void deleteContact(String id) throws IOException { addressBook("ABContactDelete", "Timer", contacts(id)); }

    String addGroup(String name) throws IOException {
        return Xml.text(addressBook("ABGroupAdd", "GroupSave", "<groupAddOptions><fRenameOnMsgrConflict>false</fRenameOnMsgrConflict></groupAddOptions>"
                + "<groupInfo><GroupInfo><name>" + Codec.xml(name) + "</name><groupType>C8529CE2-6EAD-434d-881F-341E17DB3FF8</groupType>"
                + "<fMessenger>false</fMessenger></GroupInfo></groupInfo>"), "guid");
    }

    void renameGroup(String id, String name) throws IOException {
        addressBook("ABGroupUpdate", "GroupSave", "<groups><Group><groupId>" + id + "</groupId><groupInfo><name>" + Codec.xml(name)
                + "</name></groupInfo><propertiesChanged>GroupName</propertiesChanged></Group></groups>");
    }

    void deleteGroup(String id) throws IOException { addressBook("ABGroupDelete", "Timer", group(id)); }
    void addToGroup(String contactId, String groupId) throws IOException { addressBook("ABGroupContactAdd", "GroupSave", group(groupId) + contacts(contactId)); }
    void removeFromGroup(String contactId, String groupId) throws IOException { addressBook("ABGroupContactDelete", "GroupSave", contacts(contactId) + group(groupId)); }

    private static String contacts(String id) { return "<contacts><Contact><contactId>" + id + "</contactId></Contact></contacts>"; }
    private static String group(String id) { return "<groupFilter><groupIds><guid>" + id + "</guid></groupIds></groupFilter>"; }

    private Element addressBook(String action, String scenario, String content) throws IOException {
        return contactService(ADDRESS_BOOK, action, scenario, "<abId>" + NO_ID + "</abId>" + content);
    }

    private Element sharing(String action, String scenario, String content) throws IOException { return contactService(SHARING, action, scenario, content); }

    private Element contactService(String url, String action, String scenario, String content) throws IOException {
        return call(url, NS_AB + "/" + action, "<ABApplicationHeader xmlns=\"" + NS_AB + "\"><ApplicationId>" + APP_ID + "</ApplicationId>"
                + "<IsMigration>false</IsMigration><PartnerScenario>" + scenario + "</PartnerScenario></ABApplicationHeader>"
                + "<ABAuthHeader xmlns=\"" + NS_AB + "\"><ManagedGroupRequest>false</ManagedGroupRequest><TicketToken>" + Codec.xml(token)
                + "</TicketToken></ABAuthHeader>", "<" + action + " xmlns=\"" + NS_AB + "\">" + content + "</" + action + ">");
    }

    // --- Roaming profile -----------------------------------------------------------------------------------------

    /** The personal message stored on the server, or null. */
    String personalMessage(String cid) throws IOException {
        Element reply = storage("GetProfile", "Initial", "<profileHandle><Alias><Name>" + Codec.xml(cid) + "</Name><NameSpace>MyCidStuff</NameSpace></Alias>"
                + "<RelationshipName>MyProfile</RelationshipName></profileHandle><profileAttributes><ResourceID>true</ResourceID>"
                + "<ExpressionProfileAttributes><DisplayName>true</DisplayName><PersonalStatus>true</PersonalStatus></ExpressionProfileAttributes>"
                + "</profileAttributes>");
        return Xml.text(reply, "PersonalStatus");
    }

    /** Replaces the user's picture on the server. */
    void storePicture(byte[] image) throws IOException { storage("UpdateDocument", "RoamingIdentityChanged", pictureDocument(image)); }

    static String pictureDocument(byte[] image) {
        return "<document xsi:type=\"Photo\"><Name>PhotoName</Name><DocumentStreams><DocumentStream xsi:type=\"PhotoStream\"><MimeType>"
                + (image.length > 1 && image[0] == (byte) 0xff ? "image/jpeg" : "image/png") + "</MimeType><Data>" + Codec.base64(image)
                + "</Data><DataSize>0</DataSize><DocumentStreamType>UserTileStatic</DocumentStreamType></DocumentStream></DocumentStreams></document>";
    }

    private Element storage(String action, String scenario, String content) throws IOException {
        return call(STORAGE, NS_STORAGE + "/" + action, "<StorageApplicationHeader xmlns=\"" + NS_STORAGE + "\"><ApplicationID>Messenger Client 8.5"
                + "</ApplicationID><Scenario>" + scenario + "</Scenario></StorageApplicationHeader><StorageUserHeader xmlns=\"" + NS_STORAGE + "\"><Puid>0</Puid>"
                + "<TicketToken>" + Codec.xml(token) + "</TicketToken></StorageUserHeader>", "<" + action + " xmlns=\"" + NS_STORAGE + "\">" + content + "</" + action + ">");
    }

    /** SHA-1 of the figure the server sends for people without a picture; learned on first use. */
    private String noPicture;

    /** The picture the server keeps for a person, or null if there is none. id: their address book GUID, which CrossTalk also uses here. */
    synchronized byte[] picture(String id) throws IOException {
        if (id == null || !isGuid(id)) return null;
        if (noPicture == null) noPicture = digest(get(PICTURES + NO_ID + "/im"));
        byte[] image = get(PICTURES + id.toLowerCase(Locale.US) + "/im");
        return image == null || digest(image).equals(noPicture) ? null : image;
    }

    static boolean isGuid(String s) { return s.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"); }
    private static String digest(byte[] b) { return b == null ? "" : Codec.base64(Codec.digest("SHA-1", b)); }

    // --- Offline messages ----------------------------------------------------------------------------------------

    String offlineMessage(String id) throws IOException {
        String s = Xml.text(offline("GetMessage", "<messageId>" + Codec.xml(id) + "</messageId><alsoMarkAsRead>true</alsoMarkAsRead>"), "GetMessageResult");
        if (s == null) throw new IOException("Empty offline message");
        return s;
    }

    void deleteOfflineMessage(String id) throws IOException { offline("DeleteMessages", "<messageIds><messageId>" + Codec.xml(id) + "</messageId></messageIds>"); }

    private Element offline(String action, String content) throws IOException {
        // This service wants the ticket without its "t=" prefix.
        String t = token.startsWith("t=") ? token.substring(2) : token;
        int amp = t.indexOf("&p=");
        return call(OFFLINE_READ, NS_OIM + "/" + action, "<PassportCookie xmlns=\"" + NS_OIM + "\"><t>" + Codec.xml(amp < 0 ? t : t.substring(0, amp))
                + "</t><p></p></PassportCookie>", "<" + action + " xmlns=\"" + NS_OIM + "\">" + content + "</" + action + ">");
    }

    void sendOfflineMessage(String from, String name, String to, String text, String runId, int number) throws IOException {
        String encoded = Codec.base64(Codec.utf8(text)).replaceAll("(.{76})", "$1\r\n");
        String mail = "MIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n"
                + "X-OIM-Message-Type: OfflineMessage\r\nX-OIM-Run-Id: " + runId + "\r\nX-OIM-Sequence-Num: " + number + "\r\n\r\n" + encoded;
        call(OFFLINE_SEND, NS_OIM_SEND + "Store2", "<From memberName=\"" + Codec.xml(from) + "\" friendlyName=\"=?utf-8?B?" + Codec.base64(Codec.utf8(name))
                + "?=\" xml:lang=\"en-US\" proxy=\"MSNMSGR\" xmlns=\"" + NS_OIM_SEND + "\" msnpVer=\"MSNP15\" buildVer=\"" + Auth.CLIENT_VERSION + "\"/>"
                + "<To memberName=\"" + Codec.xml(to) + "\" xmlns=\"" + NS_OIM_SEND + "\"/><Ticket passport=\"" + Codec.xml(token) + "\" appid=\""
                + Codec.xml(Auth.PRODUCT_ID) + "\" lockkey=\"" + Auth.challenge("0") + "\" xmlns=\"" + NS_OIM_SEND + "\"/>"
                + "<Sequence xmlns=\"http://schemas.xmlsoap.org/ws/2003/03/rm\"><Identifier xmlns=\"http://schemas.xmlsoap.org/ws/2002/07/utility\">"
                + "http://messenger.msn.com</Identifier><MessageNumber>" + number + "</MessageNumber></Sequence>",
                "<MessageType xmlns=\"" + NS_OIM_SEND + "\">text</MessageType><Content xmlns=\"" + NS_OIM_SEND + "\">" + mail.replace("\r", "&#13;") + "</Content>");
    }

    // --- Transport -----------------------------------------------------------------------------------------------

    private Element call(String url, String action, String header, String body) throws IOException {
        return post(url, "text/xml; charset=utf-8", action, "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
                + " xmlns:xsd=\"http://www.w3.org/2001/XMLSchema\"><soap:Header>" + header + "</soap:Header><soap:Body>" + body + "</soap:Body></soap:Envelope>");
    }

    private HttpsURLConnection open(String url) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
        c.setSSLSocketFactory(tls);
        c.setHostnameVerifier(new StrictHostNames());
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "MSN Messenger");
        c.setRequestProperty("Connection", "close"); // pooled connections are unreliable on Android 2.3
        return c;
    }

    /** Null if there is nothing at that address. */
    private byte[] get(String url) throws IOException {
        HttpsURLConnection c = open(url);
        try {
            int status = c.getResponseCode();
            if (status == 404) return null;
            if (status != 200) throw new IOException("HTTP " + status);
            return readAll(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    private Element post(String url, String type, String action, String text) throws IOException {
        byte[] body = Codec.utf8(text);
        HttpsURLConnection c = open(url);
        try {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", type);
            if (action != null) c.setRequestProperty("SOAPAction", "\"" + action + "\"");
            c.setFixedLengthStreamingMode(body.length);
            c.getOutputStream().write(body);
            int status = c.getResponseCode();
            String reply = Codec.utf8(readAll(status >= 400 ? c.getErrorStream() : c.getInputStream()));
            if (reply.trim().length() == 0) throw new IOException("HTTP " + status);
            Element root;
            try {
                root = Xml.parse(reply);
            } catch (IOException e) {
                throw new IOException("HTTP " + status + ", not XML");
            }
            Element fault = Xml.first(root, "Fault");
            if (fault != null) {
                String code = Xml.text(fault, "errorcode");
                if (code == null) code = Xml.text(fault, "faultcode");
                if (code == null) for (Element v : Xml.all(fault, "Value")) code = Xml.text(v); // SOAP 1.2: the last one is the subcode
                String message = Xml.text(fault, "faultstring");
                if (message == null) message = Xml.text(fault, "Text");
                code = String.valueOf(code).trim();
                throw new Fault(code.substring(code.indexOf(':') + 1), message == null ? code : message.trim());
            }
            if (status >= 400) throw new IOException("HTTP " + status);
            return root;
        } finally {
            c.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        if (in == null) return new byte[0];
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n = in.read(b); n >= 0; n = in.read(b)) {
            out.write(b, 0, n);
            if (out.size() > MAX_RESPONSE) throw new IOException("Response too large");
        }
        return out.toByteArray();
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }

    private static String date(long offset) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(System.currentTimeMillis() + offset));
    }
}
