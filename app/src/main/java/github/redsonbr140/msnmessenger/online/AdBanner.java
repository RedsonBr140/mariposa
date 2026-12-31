package github.redsonbr140.msnmessenger.online;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.text.Html;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;

import github.redsonbr140.msnmessenger.ui.WebInfoActivity;

import java.io.IOException;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The banner strip under the contact list, from the page that CrossTalk serves to Windows Live Messenger in place of Microsoft's
 * advertisements: one link around one image, another one each time. The requests carry nothing about the user or the phone.
 */
public final class AdBanner {
    /** What CrossTalk's configuration tells Messenger. */
    private static final long REFRESH = 300 * 1000;
    private static final Pattern LINK = Pattern.compile("<a\\b[^>]*?\\bhref\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>", Pattern.CASE_INSENSITIVE),
            IMAGE = Pattern.compile("<img\\b[^>]*?\\bsrc\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final int MAX_PAGE = 64 * 1024, MAX_IMAGE = 512 * 1024, MAX_WIDTH = 1280;

    private final Bitmap image;
    private final String link;

    private AdBanner(Bitmap image, String link) { this.image = image; this.link = link; }

    /** Hides the strip, then shows it once there is a banner to put in it, and changes that now and then while it is on screen. */
    public static void attach(Activity activity, View adView, ImageView adImage) {
        adView.setVisibility(View.GONE);
        String url = ServiceConfig.get(activity, ServiceConfig.ADS_URL);
        if (url.length() == 0) return;
        show(activity, adView, adImage, url);
        Handler main = new Handler();
        main.postDelayed(new Runnable() {
            @Override public void run() {
                if (activity.isFinishing()) return;
                if (adView.getWindowVisibility() == View.VISIBLE) show(activity, adView, adImage, url);
                main.postDelayed(this, REFRESH);
            }
        }, REFRESH);
    }

    /** If this fails, the banner before it stays. */
    private static void show(Activity activity, View adView, ImageView adImage, String url) {
        Context context = activity.getApplicationContext();
        Background.run(activity, () -> load(context, url), (ad, error) -> {
            if (error != null) Log.w("AdBanner", "No banner", error);
            if (ad == null) return;
            adImage.setImageBitmap(ad.image);
            adView.setVisibility(View.VISIBLE);
            adView.setOnClickListener(WebPages.isWeb(ad.link) ? v -> WebInfoActivity.open(activity, ad.link) : null);
        });
    }

    private static AdBanner load(Context context, String url) throws Exception {
        Http.Response page = Http.get(context, url, MAX_PAGE);
        if (!page.ok()) throw new IOException("HTTP " + page.status);
        Matcher source = IMAGE.matcher(page.text()), link = LINK.matcher(page.text());
        if (!source.find()) return null;
        // The page names an http address, but the server has https too.
        String address = new URL(new URL(url), Html.fromHtml(source.group(1)).toString()).toString().replaceFirst("^http:", "https:");
        Http.Response image = Http.get(context, address, MAX_IMAGE);
        Bitmap bitmap = image.ok() ? decode(image.body) : null;
        return bitmap == null ? null : new AdBanner(bitmap, link.find() ? Html.fromHtml(link.group(1)).toString() : "");
    }

    private static Bitmap decode(byte[] data) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > MAX_WIDTH) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (b != null) b.setDensity(DisplayMetrics.DENSITY_MEDIUM);   // made for computer screens: the same size on any phone
        return b;
    }
}
