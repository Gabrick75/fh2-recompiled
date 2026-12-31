package android.widget;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;

import com.forzahorizon2.desktop.Host;

public class ListPopupWindow {
    private final Context context;
    private ListAdapter adapter;
    private View anchor;
    private Drawable background;
    private int gravity = Gravity.START, width;
    private AdapterView.OnItemClickListener listener;
    private ScrollView view;

    public ListPopupWindow(Context context) {
        this.context = context;
    }

    public void setAdapter(ListAdapter adapter) { this.adapter = adapter; }
    public void setAnchorView(View anchor) { this.anchor = anchor; }
    public void setBackgroundDrawable(Drawable background) { this.background = background; }
    public void setDropDownGravity(int gravity) { this.gravity = gravity; }
    public void setContentWidth(int width) { this.width = width; }
    public void setModal(boolean modal) {}
    public void setOnItemClickListener(AdapterView.OnItemClickListener listener) { this.listener = listener; }

    public View anchor() { return anchor; }
    public int width() { return width; }
    public boolean atEnd() { return (gravity & 0x07) == Gravity.RIGHT; }

    public void show() {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < adapter.getCount(); i++) {
            View item = adapter.getView(i, null, column);
            StateListDrawable states = new StateListDrawable();
            GradientDrawable pressed = new GradientDrawable();
            pressed.setColor(0x22FFFFFF);
            states.addState(new int[] {android.R.attr.state_pressed}, pressed);
            states.addState(new int[0], new android.graphics.drawable.ColorDrawable(0));
            item.setBackground(states);
            int index = i;
            item.setOnClickListener(v -> listener.onItemClick(null, v, index, index));
            column.addView(item);
        }
        view = new ScrollView(context);
        view.setBackground(background);
        view.setClipToOutline(true);
        view.addView(column);
        Host.popup(this, view);
    }

    public void dismiss() { Host.popup(null, null); }
}
