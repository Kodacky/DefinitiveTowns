package com.definitivetowns.api.event;

import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;

/** Base for cancellable Definitive Towns events. */
public abstract class DtEvent extends Event implements Cancellable {
    private boolean cancelled;

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }
}
