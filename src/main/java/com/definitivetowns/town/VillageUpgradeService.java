package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.util.Result;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The Village upgrade paths bought in Village Upgrades (village-upgrades.yml): Crop Growth (wheat) and Claim
 * Size (grass block). Each path is a ladder bought step by step; the level is stored in the town's upgrade map
 * ({@code village_crop_growth}, {@code village_claim_size}) and stays when the village becomes a Town; Crop Growth
 * only works for Villages.
 * Paid like every upgrade: town treasury, then the buyer's personal account, then their wallet.
 */
public final class VillageUpgradeService {
    public enum Path {
        CROP_GROWTH("crop-growth", "percent"),
        CLAIM_SIZE("claim-size", "size");

        private final String key;
        private final String valueKey;

        Path(String key, String valueKey) {
            this.key = key;
            this.valueKey = valueKey;
        }

        public String key() {
            return key;
        }

        String storeKey() {
            return "village_" + key.replace('-', '_');
        }

        public static Path parse(String s) {
            for (Path p : values()) if (p.key.equalsIgnoreCase(s) || p.name().equalsIgnoreCase(s)) return p;
            return null;
        }
    }

    /** One step of a path: its value (percent or claim side) and price. */
    public record Step(double value, double price) {
    }

    private final DefinitiveTowns plugin;
    private final Map<Path, List<Step>> steps = new EnumMap<>(Path.class);

    public VillageUpgradeService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public void load() {
        steps.clear();
        var cfg = plugin.configs().get("village-upgrades.yml");
        for (Path path : Path.values()) {
            List<Step> list = new ArrayList<>();
            for (Map<?, ?> m : cfg.getMapList(path.key)) {
                double value = m.get(path.valueKey) instanceof Number n ? n.doubleValue() : 0;
                double price = m.get("price") instanceof Number n ? n.doubleValue() : 0;
                list.add(new Step(value, price));
            }
            steps.put(path, list);
        }
    }

    public List<Step> steps(Path path) {
        return Collections.unmodifiableList(steps.getOrDefault(path, List.of()));
    }

    public int level(Town town, Path path) {
        return Math.min(town.upgradeLevel(path.storeKey()), steps(path).size());
    }

    /** Value of the path's highest bought step (0 before the first). */
    public double value(Town town, Path path) {
        int level = level(town, path);
        return level <= 0 ? 0 : steps(path).get(level - 1).value();
    }

    /** Crop Growth: percent less time crops need to grow fully on the town's land. */
    public double cropBonus(Town town) {
        // the Village's own upgrade: it stops working once the village becomes a Town
        if (town == null || town.tier() >= 2) return 0;
        return plugin.isEnabled(Feature.TOWN_UPGRADES) ? value(town, Path.CROP_GROWTH) : 0;
    }

    /** Claim side bought through Claim Size (0 before the first step). */
    public int claimSide(Town town) {
        return plugin.isEnabled(Feature.TOWN_UPGRADES) ? (int) value(town, Path.CLAIM_SIZE) : 0;
    }

    /** Buys the path's next step (managers only). Claim Size claims the bigger square first; a blocked area costs nothing. */
    public Result buy(Player p, Town town, Path path) {
        if (!plugin.isEnabled(Feature.TOWN_UPGRADES)) return Result.fail("module-disabled");
        boolean cheat = plugin.cheat(p);
        if (!cheat && !town.role(p.getUniqueId()).canManage()) return Result.fail("town-upgrades.no-permission");
        int next = level(town, path) + 1;
        if (next > steps(path).size()) return Result.fail("village-upgrades.max", "upgrade", pathName(path));
        Step step = steps(path).get(next - 1);
        if (!cheat && !plugin.economy().available()) return Result.fail("economy-unavailable");
        if (!cheat) {
            Result affordable = plugin.townUpgrades().canPay(p, town, step.price());
            if (affordable != null) return affordable;
        }
        int side = (int) step.value();
        boolean grows = path == Path.CLAIM_SIZE && side > plugin.townUpgrades().claimSide(town)
                && plugin.isEnabled(Feature.CLAIMS) && town.centerWorld() != null;
        int lo = -(side - 1) / 2, hi = side / 2;
        if (grows) {
            Result area = plugin.claims().checkTownSquare(town.centerWorld(), town.centerX(), town.centerZ(), lo, hi, town.mayor(), town.id());
            if (!area.success()) return area;
        }
        if (!cheat) {
            Result paid = plugin.townUpgrades().charge(p, town, step.price());
            if (!paid.success()) return paid;
        }
        town.setUpgradeLevel(path.storeKey(), next);
        if (grows) plugin.claims().claimTownSquare(town, town.centerWorld(), town.centerX(), town.centerZ(), lo, hi);
        plugin.towns().save(true);
        String name = stepName(path, step);
        plugin.towns().broadcast(town, "village-upgrades.bought-broadcast", "player", p.getName(), "upgrade", name);
        return Result.ok("village-upgrades.bought", "upgrade", name, "price", plugin.economy().format(step.price()));
    }

    public String pathName(Path path) {
        return plugin.messages().get("village-upgrades." + path.key + ".name");
    }

    /** "Crop Growth +10%" / "Land 5x5". */
    public String stepName(Path path, Step step) {
        int v = (int) Math.round(step.value());
        return plugin.messages().get("village-upgrades." + path.key + ".step", "value", v, "size", v);
    }
}
