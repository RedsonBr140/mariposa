package github.redsonbr140.msnmessenger.compat;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/** Opens the options menu on phones without a menu key. The original relied on that key, or on Android drawing one. */
public final class MenuButton {
    private MenuButton() { }

    /** Call after setContentView. Returns the button, or null where the phone has a menu key. */
    public static View attach(Activity activity) {
        if (!Compat.atLeast(11) || (Compat.atLeast(14) && ViewConfiguration.get(activity).hasPermanentMenuKey())) return null;
        float dp = activity.getResources().getDisplayMetrics().density;
        View button = new Dots(activity);
        button.setContentDescription("Menu");
        button.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { activity.openOptionsMenu(); } });
        ((ViewGroup) activity.findViewById(android.R.id.content)).addView(button,
                new FrameLayout.LayoutParams((int) (32 * dp), (int) (40 * dp), Gravity.TOP | Gravity.RIGHT));
        return button;
    }

    private static final class Dots extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Dots(Context context) { super(context); }

        @Override protected void onDraw(Canvas canvas) {
            float dp = getResources().getDisplayMetrics().density, x = getWidth() / 2f, y = getHeight() / 2f;
            paint.setColor(isPressed() ? 0xffffffff : 0xff808080);
            for (int i = -1; i <= 1; i++) canvas.drawCircle(x, y + i * 7 * dp, 2.2f * dp, paint);
        }

        @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }
    }
}
