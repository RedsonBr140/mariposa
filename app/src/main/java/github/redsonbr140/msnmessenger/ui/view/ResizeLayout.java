package github.redsonbr140.msnmessenger.ui.view;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.RelativeLayout;

/** Reports height changes, which is how the chat screen notices the soft keyboard opening and closing. */
public class ResizeLayout extends RelativeLayout {
    public interface OnHeightChangedListener { void onHeightChanged(int height, int oldHeight); }

    private OnHeightChangedListener listener;

    public ResizeLayout(Context context, AttributeSet attrs) { super(context, attrs); }
    public ResizeLayout(Context context, AttributeSet attrs, int style) { super(context, attrs, style); }

    public void setOnHeightChangedListener(OnHeightChangedListener l) { listener = l; }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (listener != null && h != oldH) listener.onHeightChanged(h, oldH);
    }
}
