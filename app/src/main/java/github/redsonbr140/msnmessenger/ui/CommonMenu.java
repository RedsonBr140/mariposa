package github.redsonbr140.msnmessenger.ui;

import android.content.pm.PackageManager;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.online.ServiceConfig;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

/** Menu entries that sign-in and the contact list have in common. */
final class CommonMenu {
    private CommonMenu() { }

    static void help(BaseActivity screen) {
        new MsnDialog(screen, R.string.help, R.drawable.dialog_title_is).message(R.string.help_details).positive(R.string.dialog_str_ensure, null).show();
    }

    static void about(BaseActivity screen) {
        String version;
        try { version = screen.getPackageManager().getPackageInfo(screen.getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException e) { throw new IllegalStateException(e); }
        new MsnDialog(screen, R.string.about, R.drawable.pop_icon_about).message(screen.getString(R.string.shell_about, version))
                .positive(R.string.dialog_str_ensure, null).show();
    }

    static void feedback(BaseActivity screen) {
        WebInfoActivity.open(screen, ServiceConfig.get(screen, ServiceConfig.FEEDBACK_URL));
    }
}
