package github.redsonbr140.msnmessenger.online;

import android.app.Activity;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.ui.BaseActivity;
import github.redsonbr140.msnmessenger.ui.UpdateDialogActivity;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.io.IOException;

/** Looks for a newer version at the addresses in update.url, taking the first that answers. Nothing is downloaded before the user agrees. */
public final class UpdateChecker {
    private static final int MAX_ANSWER = 64 * 1024;

    private UpdateChecker() { }

    /** When the user did not ask, only a newer version shows anything. */
    public static void check(Activity activity, boolean userAsked) {
        String url = ServiceConfig.get(activity, ServiceConfig.UPDATE_URL);
        if (url.length() == 0) {
            if (userAsked) say(activity, R.string.update_no_source);
            return;
        }
        Context context = activity.getApplicationContext();
        ProgressDialog wait = userAsked ? ProgressDialog.show(activity.getParent() != null ? activity.getParent() : activity, null, activity.getString(R.string.update_checking), true, true) : null;
        if (wait != null && activity instanceof BaseActivity) ((BaseActivity) activity).own(wait);
        Background.run(activity, () -> fetch(context, url), (update, error) -> {
            if (wait != null) {
                if (!wait.isShowing()) return;
                wait.dismiss();
            }
            if (update != null && update.versionCode > installedVersion(context)) {
                activity.startActivity(new Intent(activity, UpdateDialogActivity.class)
                        .putExtra(UpdateDialogActivity.UPDATE, update.toJson()));
            } else if (userAsked) {
                say(activity, update != null ? R.string.contact_newest : R.string.update_check_failed);
            }
        });
    }

    private static Update fetch(Context context, String urls) throws Exception {
        Update.clean(context);
        Exception failure = null;
        for (String url : urls.split(" +")) {
            try {
                Http.Response r = Http.get(context, url, MAX_ANSWER);
                if (r.ok()) return new Update(r.text());
                failure = new IOException("HTTP " + r.status);
            } catch (Exception e) {
                failure = e;
            }
            Log.w("UpdateChecker", "No answer from " + url, failure);
        }
        throw failure;
    }

    private static int installedVersion(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void say(Activity activity, int message) {
        MsnDialog.info(activity, activity.getString(message));
    }
}
