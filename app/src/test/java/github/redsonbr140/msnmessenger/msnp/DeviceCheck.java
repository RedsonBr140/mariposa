package github.redsonbr140.msnmessenger.msnp;

import java.io.FileInputStream;
import java.net.URL;

import javax.net.ssl.HttpsURLConnection;

/** Runs on a phone through app_process (see test.sh device): the parts that depend on the phone's own cryptography and XML. */
public class DeviceCheck {
    public static void main(String[] a) throws Exception {
        String c = "1557013157198894133";
        System.out.println("challenge " + Auth.challenge(c).equals(SelfCheck.serverChallenge(c, Auth.PRODUCT_ID, Auth.PRODUCT_KEY)));
        System.out.println("sign-in proof " + Codec.base64(Codec.digest("SHA-1", Codec.utf8(Auth.ssoResponse(Codec.base64(new byte[24]), "0123456789abcdef", new byte[8])))));
        System.out.println("xml " + Session.personalMessage("<Data><PSM>1 < 2 &#x26; 3</PSM></Data>").equals("1 < 2 & 3"));
        System.out.println("offline message date " + (Session.parseOffline("Date: 30 Dec 2026 10:00:00 -0800\n\nx", "p@q.r").time == 1798653600000L));
        Tls tls = new Tls(new FileInputStream(a[0]));
        for (int i = 1; i < a.length; i++) {
            try {
                HttpsURLConnection h = (HttpsURLConnection) new URL(a[i]).openConnection();
                h.setSSLSocketFactory(tls);
                h.setHostnameVerifier(new github.redsonbr140.msnmessenger.core.StrictHostNames());
                h.setConnectTimeout(8000);
                h.setReadTimeout(8000);
                h.setInstanceFollowRedirects(false);
                System.out.println(a[i] + " HTTP " + h.getResponseCode() + " " + h.getCipherSuite());
            } catch (Exception e) {
                Throwable t = e;
                while (t.getCause() != null) t = t.getCause();
                System.out.println(a[i] + " " + e.getClass().getSimpleName() + ": " + t.getMessage());
            }
        }
    }
}
