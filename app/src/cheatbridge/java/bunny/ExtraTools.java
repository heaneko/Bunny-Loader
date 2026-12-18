package bunny;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/**
 * "Tools" section of the Bunny Loader menu: Player Inspector, Item Inspector,
 * Tile Manipulation and Appearance. All game access goes through the native
 * requests declared in CheatBridge; this class only builds views and polls
 * text snapshots that the native side refreshes on the game thread.
 */
final class ExtraTools {
    private static final int TAB_PLAYERS = 0, TAB_ITEM = 1, TAB_TILES = 2, TAB_LOOK = 3;
    private static final long POLL_MS = 500;
    private static final int MAX_SLOT = 49;

    private static int sTab = TAB_PLAYERS;
    private static int sFollow = -1;
    private static int sItemSlot = -1;
    private static int sRadius = 5;
    private static String sBlockId = "0";
    private static int sGeneration = 0;

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

    private ExtraTools() { }

    static void show(final Activity act, final LinearLayout content) {
        final int gen = ++sGeneration;
        content.removeAllViews();

        LinearLayout tabs = new LinearLayout(act);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        final String[] names = {
            CheatBridge.tr("ToolsPlayers"), CheatBridge.tr("ToolsItem"),
            CheatBridge.tr("ToolsTiles"), CheatBridge.tr("ToolsLook"),
        };
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            TextView b = CheatBridge.text(act, names[i], 13, CheatBridge.INK);
            b.setSingleLine(true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(CheatBridge.px(act, 10), 0, CheatBridge.px(act, 10), 0);
            b.setBackground(i == sTab ? CheatBridge.gold(act, false) : CheatBridge.well(act, false));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { sTab = k; show(act, content); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, CheatBridge.px(act, 32));
            lp.rightMargin = CheatBridge.px(act, 4);
            tabs.addView(b, lp);
        }
        content.addView(tabs, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(act);
        final LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, CheatBridge.px(act, 6), 0, CheatBridge.px(act, 6));
        scroll.addView(body, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(scroll, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        if (sTab == TAB_LOOK) {
            safeInspector(false);
            buildLook(act, body, content);
            return;
        }

        if (!safeInWorld()) {
            safeInspector(false);
            body.addView(note(act, CheatBridge.tr("ToolsEnterWorld")));
            return;
        }
        if (safeBlocked()) {
            safeInspector(false);
            body.addView(note(act, CheatBridge.tr("ToolsBlocked")));
            return;
        }

        if (sTab == TAB_PLAYERS) buildPlayers(act, body, gen);
        else if (sTab == TAB_ITEM) buildItem(act, body, gen);
        else buildTiles(act, body);
    }

    // ------------------------------------------------------------------ players

    private static void buildPlayers(final Activity act, final LinearLayout body, final int gen) {
        safeInspector(true);
        final LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        body.addView(list);
        final String[] last = {null};

        final Runnable poll = new Runnable() {
            @Override public void run() {
                if (gen != sGeneration || !body.isAttachedToWindow()) {
                    if (gen == sGeneration) safeInspector(false);
                    return;
                }
                String[] lines = null;
                try { lines = CheatBridge.nPlayerSnapshot(); } catch (Throwable t) { }
                String key = join(lines) + "#" + sFollow;
                if (!key.equals(last[0])) {
                    last[0] = key;
                    fillPlayers(act, list, lines);
                }
                HANDLER.postDelayed(this, POLL_MS);
            }
        };
        HANDLER.post(poll);
    }

    private static void fillPlayers(final Activity act, LinearLayout list, String[] lines) {
        list.removeAllViews();
        if (lines == null || lines.length == 0) {
            list.addView(note(act, CheatBridge.tr("PlayersEmpty")));
            return;
        }
        for (String line : lines) {
            final String[] f = line.split("\\|", -1);
            if (f.length < 9) continue;
            final int index = parseInt(f[0], -1);
            final boolean self = "1".equals(f[8]);
            final boolean dead = "1".equals(f[7]);

            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(CheatBridge.px(act, 8), CheatBridge.px(act, 6), CheatBridge.px(act, 8), CheatBridge.px(act, 6));
            row.setBackground(CheatBridge.well(act, false));

            String title = "#" + f[0] + "  " + f[1] + (self ? "  (you)" : "") + (dead ? "  [dead]" : "");
            row.addView(CheatBridge.text(act, title, 14, CheatBridge.INK));
            String info = "HP " + f[2] + "/" + f[3] + "   X " + f[4] + "  Y " + f[5] + "   " + f[6] + " tiles";
            row.addView(CheatBridge.text(act, info, 11, CheatBridge.INK_DIM));

            if (!self) {
                LinearLayout buttons = new LinearLayout(act);
                buttons.setOrientation(LinearLayout.HORIZONTAL);
                buttons.setPadding(0, CheatBridge.px(act, 4), 0, 0);
                buttons.addView(button(act, CheatBridge.tr("PlayerTeleport"), false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try { CheatBridge.nPlayerTeleport(index); } catch (Throwable t) { }
                    }
                }));
                final boolean following = sFollow == index;
                buttons.addView(button(act, CheatBridge.tr(following ? "PlayerStopFollow" : "PlayerFollow"), following,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            sFollow = following ? -1 : index;
                            try { CheatBridge.nPlayerFollow(sFollow); } catch (Throwable t) { }
                        }
                    }));
                row.addView(buttons);
            }
            addGap(act, list, row);
        }
    }

    // --------------------------------------------------------------------- item

    private static void buildItem(final Activity act, final LinearLayout body, final int gen) {
        safeInspector(true);
        try { CheatBridge.nItemSlot(sItemSlot); } catch (Throwable t) { }

        LinearLayout slotRow = new LinearLayout(act);
        slotRow.setOrientation(LinearLayout.HORIZONTAL);
        slotRow.setGravity(Gravity.CENTER_VERTICAL);
        final TextView slotLabel = CheatBridge.text(act, slotText(), 14, CheatBridge.INK);
        slotLabel.setGravity(Gravity.CENTER);
        slotRow.addView(button(act, "<", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                sItemSlot = sItemSlot <= -1 ? MAX_SLOT : sItemSlot - 1;
                changeSlot(act, body, gen);
            }
        }));
        slotRow.addView(slotLabel, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        slotRow.addView(button(act, ">", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                sItemSlot = sItemSlot >= MAX_SLOT ? -1 : sItemSlot + 1;
                changeSlot(act, body, gen);
            }
        }));
        body.addView(slotRow);
        body.addView(note(act, CheatBridge.tr("ItemHint")));

        final LinearLayout rows = new LinearLayout(act);
        rows.setOrientation(LinearLayout.VERTICAL);
        body.addView(rows);
        final Map<String, TextView> values = new HashMap<String, TextView>();
        final String[] built = {null};

        final Runnable poll = new Runnable() {
            @Override public void run() {
                if (gen != sGeneration || !body.isAttachedToWindow()) {
                    if (gen == sGeneration) safeInspector(false);
                    return;
                }
                String[] lines = null;
                try { lines = CheatBridge.nItemSnapshot(); } catch (Throwable t) { }
                if (lines != null && lines.length > 1) {
                    String layout = layoutKey(lines);
                    if (!layout.equals(built[0])) {
                        built[0] = layout;
                        values.clear();
                        rows.removeAllViews();
                        for (int i = 1; i < lines.length; i++) addItemRow(act, rows, values, lines[i]);
                    } else {
                        for (int i = 1; i < lines.length; i++) {
                            String[] f = lines[i].split("\\|", -1);
                            TextView t = f.length >= 3 ? values.get(f[0]) : null;
                            if (t != null) t.setText(f[2]);
                        }
                    }
                } else if (built[0] != null || rows.getChildCount() == 0) {
                    built[0] = null;
                    values.clear();
                    rows.removeAllViews();
                    rows.addView(note(act, CheatBridge.tr("ItemEmpty")));
                }
                HANDLER.postDelayed(this, POLL_MS);
            }
        };
        HANDLER.post(poll);
    }

    private static void changeSlot(Activity act, LinearLayout body, int gen) {
        try { CheatBridge.nItemSlot(sItemSlot); } catch (Throwable t) { }
        // Rebuild so the label, rows and poller all restart for the new slot.
        ViewGroup parent = (ViewGroup) body.getParent();
        if (parent != null && parent.getParent() instanceof LinearLayout) {
            show(act, (LinearLayout) parent.getParent());
        }
    }

    private static String slotText() {
        return sItemSlot < 0 ? CheatBridge.tr("ItemSlotHeld") : (CheatBridge.tr("ItemSlot") + " " + (sItemSlot + 1));
    }

    private static String layoutKey(String[] lines) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String[] f = lines[i].split("\\|", -1);
            b.append(f[0]).append(',');
        }
        return b.toString();
    }

    private static void addItemRow(final Activity act, LinearLayout rows, Map<String, TextView> values, String line) {
        final String[] f = line.split("\\|", -1);
        if (f.length < 3) return;
        final String name = f[0];
        final char type = f[1].length() > 0 ? f[1].charAt(0) : 'i';

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(CheatBridge.px(act, 8), CheatBridge.px(act, 4), CheatBridge.px(act, 8), CheatBridge.px(act, 4));
        row.setBackground(CheatBridge.well(act, false));

        TextView label = CheatBridge.text(act, name, 13, CheatBridge.INK);
        row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final TextView value = CheatBridge.text(act, f[2], 13, CheatBridge.INK_DIM);
        value.setMinWidth(CheatBridge.px(act, 54));
        value.setGravity(Gravity.CENTER);
        values.put(name, value);

        if (type == 'b') {
            row.addView(value);
            row.addView(button(act, CheatBridge.tr("ItemToggle"), false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    boolean on = "1".equals(String.valueOf(value.getText()));
                    try { CheatBridge.nItemSet(sItemSlot, name, on ? 0 : 1); } catch (Throwable t) { }
                }
            }));
        } else {
            final EditText edit = new EditText(act);
            edit.setSingleLine(true);
            edit.setTextSize(13);
            edit.setTextColor(CheatBridge.INK);
            edit.setHintTextColor(CheatBridge.INK_DIM);
            edit.setHint(CheatBridge.tr("ItemNewValue"));
            edit.setInputType(type == 'f'
                ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED
                : InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
            edit.setBackground(CheatBridge.pixel(act, CheatBridge.PANEL_DARK, false, false));
            edit.setPadding(CheatBridge.px(act, 6), 0, CheatBridge.px(act, 6), 0);
            row.addView(value);
            row.addView(edit, new LinearLayout.LayoutParams(CheatBridge.px(act, 80), CheatBridge.px(act, 28)));
            row.addView(button(act, CheatBridge.tr("ItemApply"), false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String raw = String.valueOf(edit.getText()).trim();
                    if (raw.length() == 0) return;
                    try {
                        CheatBridge.nItemSet(sItemSlot, name, Double.parseDouble(raw));
                        edit.setText("");
                    } catch (NumberFormatException e) {
                        CheatBridge.toast(act, CheatBridge.tr("ToolsBadNumber"));
                    } catch (Throwable t) { }
                }
            }));
        }
        addGap(act, rows, row);
    }

    // -------------------------------------------------------------------- tiles

    private static void buildTiles(final Activity act, LinearLayout body) {
        safeInspector(false);
        body.addView(note(act, CheatBridge.tr("TilesHint")));

        final TextView radiusLabel = CheatBridge.text(act, radiusText(), 13, CheatBridge.INK);
        body.addView(radiusLabel);
        SeekBar bar = new SeekBar(act);
        bar.setMax(19);
        bar.setProgress(Math.max(0, Math.min(19, sRadius - 1)));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                sRadius = p + 1;
                radiusLabel.setText(radiusText());
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        body.addView(bar, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout idRow = new LinearLayout(act);
        idRow.setOrientation(LinearLayout.HORIZONTAL);
        idRow.setGravity(Gravity.CENTER_VERTICAL);
        idRow.addView(CheatBridge.text(act, CheatBridge.tr("TilesBlockId"), 13, CheatBridge.INK));
        final EditText id = new EditText(act);
        id.setSingleLine(true);
        id.setTextSize(13);
        id.setTextColor(CheatBridge.INK);
        id.setText(sBlockId);
        id.setInputType(InputType.TYPE_CLASS_NUMBER);
        id.setBackground(CheatBridge.pixel(act, CheatBridge.PANEL_DARK, false, false));
        id.setPadding(CheatBridge.px(act, 6), 0, CheatBridge.px(act, 6), 0);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(CheatBridge.px(act, 90), CheatBridge.px(act, 30));
        ip.leftMargin = CheatBridge.px(act, 8);
        idRow.addView(id, ip);
        body.addView(idRow);

        LinearLayout r1 = new LinearLayout(act);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.setPadding(0, CheatBridge.px(act, 6), 0, 0);
        r1.addView(tileButton(act, "TilesMine", 0, id));
        r1.addView(tileButton(act, "TilesPlace", 1, id));
        body.addView(r1);
        LinearLayout r2 = new LinearLayout(act);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.setPadding(0, CheatBridge.px(act, 4), 0, 0);
        r2.addView(tileButton(act, "TilesClearWalls", 2, id));
        r2.addView(tileButton(act, "TilesPlaceWall", 3, id));
        body.addView(r2);
    }

    private static String radiusText() {
        return CheatBridge.tr("TilesRadius") + ": " + sRadius;
    }

    private static View tileButton(final Activity act, String key, final int action, final EditText id) {
        return button(act, CheatBridge.tr(key), false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                sBlockId = String.valueOf(id.getText()).trim();
                int type = parseInt(sBlockId, 0);
                if (type < 0 || type > 5000) type = 0;
                try { CheatBridge.nTileAction(action, sRadius, type); } catch (Throwable t) { }
            }
        });
    }

    // --------------------------------------------------------------------- look

    private static void buildLook(final Activity act, LinearLayout body, final LinearLayout content) {
        body.addView(note(act, CheatBridge.tr("ThemeHint")));
        for (int i = 0; i < CheatBridge.THEME_KEYS.length; i++) {
            final int k = i;
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(CheatBridge.px(act, 8), CheatBridge.px(act, 6), CheatBridge.px(act, 8), CheatBridge.px(act, 6));
            row.setBackground(i == CheatBridge.sTheme ? CheatBridge.gold(act, false) : CheatBridge.well(act, false));
            View swatch = new View(act);
            swatch.setBackground(CheatBridge.pixel(act, CheatBridge.THEMES[i][0], true, false));
            row.addView(swatch, new LinearLayout.LayoutParams(CheatBridge.px(act, 22), CheatBridge.px(act, 22)));
            TextView t = CheatBridge.text(act, CheatBridge.tr(CheatBridge.THEME_KEYS[i]), 14, CheatBridge.INK);
            t.setPadding(CheatBridge.px(act, 8), 0, 0, 0);
            row.addView(t);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    CheatBridge.applyTheme(act, k);
                    CheatBridge.toast(act, CheatBridge.tr("ThemeApplied"));
                    show(act, content);
                }
            });
            addGap(act, body, row);
        }
    }

    // ------------------------------------------------------------------ helpers

    private static View note(Activity act, String msg) {
        TextView t = CheatBridge.text(act, msg, 12, CheatBridge.INK_DIM);
        t.setPadding(CheatBridge.px(act, 4), CheatBridge.px(act, 6), CheatBridge.px(act, 4), CheatBridge.px(act, 6));
        return t;
    }

    private static View button(Activity act, String label, boolean on, View.OnClickListener l) {
        TextView b = CheatBridge.text(act, label, 12, CheatBridge.INK);
        b.setSingleLine(true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(CheatBridge.px(act, 10), 0, CheatBridge.px(act, 10), 0);
        b.setBackground(CheatBridge.actionBackground(act, on));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, CheatBridge.px(act, 28));
        lp.rightMargin = CheatBridge.px(act, 4);
        b.setLayoutParams(lp);
        return b;
    }

    private static void addGap(Activity act, LinearLayout parent, View child) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = CheatBridge.px(act, 4);
        parent.addView(child, lp);
    }

    private static String join(String[] lines) {
        if (lines == null) return "";
        StringBuilder b = new StringBuilder();
        for (String s : lines) b.append(s).append('\n');
        return b.toString();
    }

    private static int parseInt(String s, int fallback) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return fallback; }
    }

    private static boolean safeInWorld() {
        try { return CheatBridge.nInWorld(); } catch (Throwable t) { return false; }
    }

    private static boolean safeBlocked() {
        try { return CheatBridge.nCheatsBlocked(); } catch (Throwable t) { return true; }
    }

    private static void safeInspector(boolean on) {
        try { CheatBridge.nSetInspectorActive(on); } catch (Throwable t) { }
    }
}
