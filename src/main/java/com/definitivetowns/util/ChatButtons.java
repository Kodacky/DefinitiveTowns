package com.definitivetowns.util;

import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Chat lines with clickable buttons, e.g. "[Banking] ... click [COLLECT]" or "[DTOWN] ... [Accept] [Decline]".
 * The message text (already coloured) contains %name% markers; each one is replaced by its button.
 */
public final class ChatButtons {
    /** label and hover are colour-coded text; command runs when clicked (with the leading /). */
    public record Button(String label, String command, String hover) {
    }

    private ChatButtons() {
    }

    @SuppressWarnings("deprecation") // legacy colour codes are what messages.yml uses
    public static void send(Player p, String text, Map<String, Button> buttons) {
        List<BaseComponent> line = new ArrayList<>();
        String rest = text;
        while (!rest.isEmpty()) {
            int best = -1;
            String key = null;
            for (String k : buttons.keySet()) {
                int i = rest.indexOf("%" + k + "%");
                if (i >= 0 && (best < 0 || i < best)) {
                    best = i;
                    key = k;
                }
            }
            if (key == null) {
                for (BaseComponent c : TextComponent.fromLegacyText(rest)) line.add(c);
                break;
            }
            if (best > 0) for (BaseComponent c : TextComponent.fromLegacyText(rest.substring(0, best))) line.add(c);
            Button b = buttons.get(key);
            for (BaseComponent c : TextComponent.fromLegacyText(Text.color(b.label()))) {
                c.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, b.command()));
                if (b.hover() != null && !b.hover().isEmpty()) {
                    c.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                            new net.md_5.bungee.api.chat.hover.content.Text(Text.color(b.hover()))));
                }
                line.add(c);
            }
            rest = rest.substring(best + key.length() + 2);
        }
        p.spigot().sendMessage(line.toArray(new BaseComponent[0]));
    }
}
