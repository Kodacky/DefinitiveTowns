package com.definitivetowns.util;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.command.CommandSender;

/** Outcome of a player action: success flag plus a messages.yml key and its placeholders. */
public record Result(boolean success, String key, Object[] args) {

    public static Result ok(String key, Object... args) {
        return new Result(true, key, args);
    }

    public static Result fail(String key, Object... args) {
        return new Result(false, key, args);
    }

    public void send(CommandSender to) {
        DefinitiveTowns.get().messages().send(to, key, args);
    }
}
