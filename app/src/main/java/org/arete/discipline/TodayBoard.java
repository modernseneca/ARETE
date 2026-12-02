package org.arete.discipline;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import org.json.JSONArray;
import org.json.JSONObject;

final class TodayBoard {
    enum Tile {
        CHECK_IN("Check-in", false), FOCUS("Focus", true), RHYTHM("Rhythm", true),
        REFLECTION("Daily reflection", false), PLAN("Your plan", false),
        HABITS("Commitments", false), TASKS("Tasks", false);

        final String title;
        final boolean compact;

        Tile(String title, boolean compact) {
            this.title = title;
            this.compact = compact;
        }
    }

    final ArrayList<Tile> order = new ArrayList<>();
    private final EnumSet<Tile> hidden = EnumSet.noneOf(Tile.class);

    TodayBoard(JSONObject data) {
        order.addAll(read(data.optJSONArray("todayOrder")));
        for (Tile tile : Tile.values()) {
            if (!order.contains(tile)) order.add(tile);
        }
        hidden.addAll(read(data.optJSONArray("todayHidden")));
    }

    private static ArrayList<Tile> read(JSONArray values) {
        ArrayList<Tile> tiles = new ArrayList<>();
        if (values == null) return tiles;
        for (int i = 0; i < Math.min(values.length(), 30); i++) {
            try {
                Tile tile = Tile.valueOf(values.optString(i));
                if (!tiles.contains(tile)) tiles.add(tile);
            } catch (IllegalArgumentException ignored) {
                // Keep layouts compatible when a tile is retired.
            }
        }
        return tiles;
    }

    boolean visible(Tile tile) {
        return !hidden.contains(tile);
    }

    void setVisible(Tile tile, boolean visible) {
        if (visible) hidden.remove(tile);
        else hidden.add(tile);
    }

    boolean canMove(Tile tile, int offset) {
        int destination = order.indexOf(tile) + offset;
        return destination >= 0 && destination < order.size();
    }

    void move(Tile tile, int offset) {
        if (canMove(tile, offset)) {
            int index = order.indexOf(tile);
            Collections.swap(order, index, index + offset);
        }
    }

    void write(JSONObject data) {
        JSONArray ordered = new JSONArray();
        JSONArray excluded = new JSONArray();
        for (Tile tile : order) ordered.put(tile.name());
        for (Tile tile : hidden) excluded.put(tile.name());
        Store.put(data, "todayOrder", ordered);
        Store.put(data, "todayHidden", excluded);
    }
}
