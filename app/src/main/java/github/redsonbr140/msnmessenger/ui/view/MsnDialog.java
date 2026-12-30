package github.redsonbr140.msnmessenger.ui.view;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.App;
import github.redsonbr140.msnmessenger.ui.BaseActivity;
import github.redsonbr140.msnmessenger.ui.SpareFont;

/**
 * The messenger's alert dialog: a standard one under a coloured title bar with an icon.
 * <pre>new MsnDialog(this, R.string.dialog_title_prompt, R.drawable.pop_icon_about)
 *         .message(R.string.are_you_sure_close).positive(R.string.dialog_str_ensure, () -> close()).negative(R.string.cancel, null).show();</pre>
 * Every button closes the dialog; a null action does only that.
 */
public final class MsnDialog {
    public interface Choice { void onChosen(int index); }

    private final Context context;
    private final AlertDialog.Builder builder;
    private Runnable dismissed;

    public MsnDialog(Context context, int title, int icon) { this(context, context.getString(title), icon); }

    public MsnDialog(Context context, CharSequence title, int icon) {
        this.context = context;
        // A tab inside MainActivity has no window of its own that can own a dialog.
        Context owner = context instanceof Activity && ((Activity) context).getParent() != null ? ((Activity) context).getParent() : context;
        builder = new AlertDialog.Builder(owner);
        View bar = LayoutInflater.from(owner).inflate(R.layout.title, null);
        if (App.get().prefs.night()) bar.setBackgroundColor(Color.BLACK);
        ((ImageView) bar.findViewById(R.id.title_icon)).setImageResource(icon);
        ((TextView) bar.findViewById(R.id.title)).setText(SpareFont.plain(title));
        builder.setCustomTitle(bar);
        builder.setOnKeyListener(new DialogInterface.OnKeyListener() {
            @Override public boolean onKey(DialogInterface d, int key, KeyEvent event) { return key == KeyEvent.KEYCODE_SEARCH; }
        });
    }

    /** An information box: title "Notification", a text and an OK button. */
    public static AlertDialog info(Context context, CharSequence message) {
        return new MsnDialog(context, R.string.dialog_title_prompt, R.drawable.pop_icon_about)
                .message(message).positive(R.string.dialog_str_ensure, null).show();
    }

    public MsnDialog message(int text) { return message(context.getString(text)); }
    public MsnDialog message(CharSequence text) { builder.setMessage(SpareFont.plain(text)); return this; }
    public MsnDialog view(View view) { builder.setView(view); return this; }
    public MsnDialog cancelable(boolean value) { builder.setCancelable(value); return this; }

    /** A plain list; tapping an entry closes the dialog. */
    public MsnDialog items(CharSequence[] labels, Choice choice) {
        builder.setItems(labels, (dialog, which) -> choice.onChosen(which));
        return this;
    }

    /** A radio list; tapping an entry closes the dialog. Use -1 to select nothing. */
    public MsnDialog singleChoice(CharSequence[] labels, int selected, Choice choice) {
        builder.setSingleChoiceItems(labels, selected, (dialog, which) -> { dialog.dismiss(); choice.onChosen(which); });
        return this;
    }

    public MsnDialog positive(int label, Runnable action) { builder.setPositiveButton(label, listener(action)); return this; }
    public MsnDialog neutral(int label, Runnable action) { builder.setNeutralButton(label, listener(action)); return this; }
    public MsnDialog negative(int label, Runnable action) { builder.setNegativeButton(label, listener(action)); return this; }

    /** Runs when the user leaves with the back key or by tapping outside. */
    public MsnDialog onCancel(Runnable action) { builder.setOnCancelListener(dialog -> action.run()); return this; }
    public MsnDialog onDismiss(Runnable action) { dismissed = action; return this; }

    private static DialogInterface.OnClickListener listener(Runnable action) {
        return (dialog, which) -> { if (action != null) action.run(); };
    }

    public AlertDialog create() {
        AlertDialog dialog = builder.create();
        if (dismissed != null) dialog.setOnDismissListener(d -> dismissed.run());
        return dialog;
    }

    /** Shows it, unless the screen is already closing. A BaseActivity closes its dialogs when it is destroyed. */
    public AlertDialog show() {
        AlertDialog dialog = create();
        if (context instanceof Activity && ((Activity) context).isFinishing()) return dialog;
        dialog.show();
        if (context instanceof BaseActivity) ((BaseActivity) context).own(dialog);
        return dialog;
    }
}
