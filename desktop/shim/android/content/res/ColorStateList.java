package android.content.res;

import android.R;

public class ColorStateList {
    private final int[][] states;
    private final int[] colors;

    public ColorStateList(int[][] states, int[] colors) {
        this.states = states;
        this.colors = colors;
    }

    public static ColorStateList valueOf(int color) {
        return new ColorStateList(new int[][] {{}}, new int[] {color});
    }

    public int getColorForState(int[] state, int otherwise) {
        for (int i = 0; i < states.length; i++) if (matches(states[i], state)) return colors[i];
        return otherwise;
    }

    /** Whether a state set has all of a specification's states, and none of its negated ones. */
    public static boolean matches(int[] wanted, int[] state) {
        for (int want : wanted) {
            boolean has = false;
            for (int s : state) has |= s == Math.abs(want);
            if (has != want > 0) return false;
        }
        return true;
    }
}
