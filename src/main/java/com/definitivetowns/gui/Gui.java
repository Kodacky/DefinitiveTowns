package com.definitivetowns.gui;

import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Minimal chest GUI. Clicks are always cancelled (see {@link GuiListener}) and routed to the
 * handler registered for the clicked slot.
 */
public class Gui implements InventoryHolder {
    private final Inventory inventory;
    private final Map<Integer, Consumer<InventoryClickEvent>> handlers = new HashMap<>();
    private Consumer<InventoryClickEvent> bottomHandler;
    private Runnable closeHandler;
    private Runnable rightClickHandler;

    /** Every NPC / plugin GUI is a double chest. */
    public static final int ROWS = 6;

    public Gui(String title) {
        this(ROWS, title);
    }

    public Gui(int rows, String title) {
        int r = Math.max(1, Math.min(6, rows));
        this.inventory = Bukkit.createInventory(this, r * 9, Text.color(title));
    }

    public Gui set(int slot, ItemStack item, Consumer<InventoryClickEvent> handler) {
        if (slot < 0 || slot >= inventory.getSize()) return this;
        inventory.setItem(slot, item);
        if (handler != null) handlers.put(slot, handler);
        else handlers.remove(slot);
        return this;
    }

    public Gui set(int slot, ItemStack item) {
        return set(slot, item, null);
    }

    public Gui fill(ItemStack filler) {
        for (int i = 0; i < inventory.getSize(); i++) {
            if (inventory.getItem(i) == null) inventory.setItem(i, filler);
        }
        return this;
    }

    public int size() {
        return inventory.getSize();
    }

    public void open(Player player) {
        player.openInventory(inventory);
    }

    /** Called when the player clicks an item in their own inventory while this GUI is open. */
    public Gui onPlayerInventoryClick(Consumer<InventoryClickEvent> handler) {
        this.bottomHandler = handler;
        return this;
    }

    /** Called once when the player closes this GUI (or another inventory replaces it). */
    public Gui onClose(Runnable handler) {
        this.closeHandler = handler;
        return this;
    }

    /** Called for a right click anywhere in this GUI, instead of the clicked slot's handler. */
    public Gui onRightClick(Runnable handler) {
        this.rightClickHandler = handler;
        return this;
    }

    void handleClose() {
        Runnable h = closeHandler;
        closeHandler = null;
        if (h != null) h.run();
    }

    void handleBottom(InventoryClickEvent event) {
        if (bottomHandler != null) bottomHandler.accept(event);
    }

    void handle(InventoryClickEvent event) {
        if (rightClickHandler != null && event.isRightClick()) {
            rightClickHandler.run();
            return;
        }
        Consumer<InventoryClickEvent> h = handlers.get(event.getRawSlot());
        if (h != null) h.accept(event);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
