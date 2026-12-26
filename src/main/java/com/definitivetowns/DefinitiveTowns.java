package com.definitivetowns;

import com.definitivetowns.api.ApiImpl;
import com.definitivetowns.api.DefinitiveTownsApi;
import com.definitivetowns.claim.ClaimManager;
import com.definitivetowns.claim.ClaimProtectionListener;
import com.definitivetowns.command.DtCommand;
import com.definitivetowns.compat.VersionAdapter;
import com.definitivetowns.config.ConfigManager;
import com.definitivetowns.config.Messages;
import com.definitivetowns.economy.CashService;
import com.definitivetowns.economy.EconomyHook;
import com.definitivetowns.economy.TreasuryService;
import com.definitivetowns.gui.GuiListener;
import com.definitivetowns.hook.JourneyMapBridge;
import com.definitivetowns.hook.PapiExpansion;
import com.definitivetowns.hook.PlaceholderService;
import com.definitivetowns.item.CustomItemRegistry;
import com.definitivetowns.mob.MobListener;
import com.definitivetowns.mob.MobScalingService;
import com.definitivetowns.mods.ModRegistry;
import com.definitivetowns.npc.NpcListener;
import com.definitivetowns.npc.NpcManager;
import com.definitivetowns.platform.Platform;
import com.definitivetowns.platform.PlatformDetector;
import com.definitivetowns.player.CombatListener;
import com.definitivetowns.player.LevelService;
import com.definitivetowns.player.PlayerTickTask;
import com.definitivetowns.player.ProfileListener;
import com.definitivetowns.player.ProfileManager;
import com.definitivetowns.player.StatService;
import com.definitivetowns.player.VanillaXpListener;
import com.definitivetowns.player.XpSourceListener;
import com.definitivetowns.quest.QuestListener;
import com.definitivetowns.quest.QuestManager;
import com.definitivetowns.storage.Storage;
import com.definitivetowns.town.FoundingListener;
import com.definitivetowns.town.FoundingService;
import com.definitivetowns.town.TierService;
import com.definitivetowns.town.TownUpgradeService;
import com.definitivetowns.town.ChunkShopService;
import com.definitivetowns.town.PlotService;
import com.definitivetowns.town.DiplomacyService;
import com.definitivetowns.town.TownNpcService;
import com.definitivetowns.town.ChunkWandListener;
import com.definitivetowns.economy.DividendService;
import com.definitivetowns.economy.BankService;
import com.definitivetowns.economy.AccountActions;
import com.definitivetowns.economy.MoneyListener;
import com.definitivetowns.gui.ChatPrompts;
import com.definitivetowns.town.TownManager;
import com.definitivetowns.util.Keys;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;

public final class DefinitiveTowns extends JavaPlugin {
    private static DefinitiveTowns instance;

    private ConfigManager configs;
    private Messages messages;
    private Platform platform;
    private VersionAdapter compat;
    private Keys keys;
    private Storage storage;
    private EconomyHook economy;
    private ModRegistry mods;
    private CustomItemRegistry items;
    private TownManager towns;
    private FoundingService founding;
    private TierService tiers;
    private TownUpgradeService townUpgrades;
    private com.definitivetowns.combat.HealthService health;
    private com.definitivetowns.combat.DamageService damage;
    private com.definitivetowns.combat.DamageIndicators indicators;
    private com.definitivetowns.magic.StaffService staffs;
    private com.definitivetowns.town.CropWatchService cropWatch;
    private com.definitivetowns.farming.CropTimerService cropTimer;
    private com.definitivetowns.player.ClassService classes;
    private com.definitivetowns.player.NameplateService nameplates;
    private com.definitivetowns.town.VillageUpgradeService villageUpgrades;
    private com.definitivetowns.town.LawService laws;
    private com.definitivetowns.town.VisitBoostService visitBoosts;
    private ChunkShopService chunkShop;
    private PlotService plots;
    private DiplomacyService diplomacy;
    private TownNpcService townNpcs;
    private com.definitivetowns.forge.ForgeService forge;
    private com.definitivetowns.gear.ElementalGearService gear;
    private com.definitivetowns.gear.ElementalStatusService statuses;
    private com.definitivetowns.combat.ItemLoreListener itemLore;
    private com.definitivetowns.town.NpcShopService npcShop;
    private DividendService dividends;
    private BankService bank;
    private AccountActions accounts;
    private ChatPrompts prompts;
    private com.definitivetowns.gui.SignInput signInput;
    private ClaimManager claims;
    private TreasuryService treasury;
    private CashService cash;
    private ProfileManager profiles;
    private LevelService levels;
    private StatService stats;
    private MobScalingService mobs;
    private com.definitivetowns.market.FleaMarketService fleaMarket;
    private NpcManager npcs;
    private QuestManager quests;
    private PlaceholderService placeholders;
    private JourneyMapBridge journeyMap;
    private final List<BukkitTask> tasks = new ArrayList<>();

    /** Admins in cheat mode (/dt admin cheat): founding, upgrades and tier-ups skip their requirements. */
    private final java.util.Set<java.util.UUID> cheaters = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public boolean cheat(org.bukkit.entity.Player p) {
        return p != null && cheaters.contains(p.getUniqueId()) && p.hasPermission("definitivetowns.admin.cheat");
    }

    /** Toggles cheat mode; returns the new state. */
    public boolean toggleCheat(org.bukkit.entity.Player p) {
        if (!cheaters.remove(p.getUniqueId())) {
            cheaters.add(p.getUniqueId());
            return true;
        }
        return false;
    }

    public static DefinitiveTowns get() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;
        configs = new ConfigManager(this);
        configs.load();
        messages = new Messages(this);
        platform = PlatformDetector.detect(configs.main().getString("platform.mode", "AUTO"), getLogger());
        compat = new VersionAdapter(getLogger());
        keys = new Keys(this);
        storage = new Storage(this);
        economy = new EconomyHook(this);

        mods = new ModRegistry(this);
        items = new CustomItemRegistry(this);
        quests = new QuestManager(this);
        towns = new TownManager(this);
        founding = new FoundingService(this);
        tiers = new TierService(this);
        townUpgrades = new TownUpgradeService(this);
        health = new com.definitivetowns.combat.HealthService(this);
        damage = new com.definitivetowns.combat.DamageService(this);
        indicators = new com.definitivetowns.combat.DamageIndicators(this);
        staffs = new com.definitivetowns.magic.StaffService(this);
        cropWatch = new com.definitivetowns.town.CropWatchService(this);
        cropTimer = new com.definitivetowns.farming.CropTimerService(this);
        classes = new com.definitivetowns.player.ClassService(this);
        nameplates = new com.definitivetowns.player.NameplateService(this);
        villageUpgrades = new com.definitivetowns.town.VillageUpgradeService(this);
        laws = new com.definitivetowns.town.LawService(this);
        visitBoosts = new com.definitivetowns.town.VisitBoostService(this);
        chunkShop = new ChunkShopService(this);
        plots = new PlotService(this);
        diplomacy = new DiplomacyService(this);
        townNpcs = new TownNpcService(this);
        forge = new com.definitivetowns.forge.ForgeService(this);
        gear = new com.definitivetowns.gear.ElementalGearService(this);
        statuses = new com.definitivetowns.gear.ElementalStatusService(this);
        npcShop = new com.definitivetowns.town.NpcShopService(this);
        dividends = new DividendService(this);
        bank = new BankService(this);
        accounts = new AccountActions(this);
        prompts = new ChatPrompts(this);
        signInput = new com.definitivetowns.gui.SignInput(this);
        claims = new ClaimManager(this);
        treasury = new TreasuryService(this);
        cash = new CashService(this);
        profiles = new ProfileManager(this);
        levels = new LevelService(this);
        stats = new StatService(this);
        mobs = new MobScalingService(this);
        fleaMarket = new com.definitivetowns.market.FleaMarketService(this);
        npcs = new NpcManager(this);
        placeholders = new PlaceholderService(this);
        journeyMap = new JourneyMapBridge(this);

        loadContent();
        try {
            towns.load();
            claims.load();
            cash.load();
            fleaMarket.load();
            npcs.load();
            cropTimer.load();
            founding.load();
            plots.load();
            diplomacy.load();
        } catch (com.definitivetowns.storage.UnreadableDataException e) {
            storage.lock(); // empty data must never replace what is in the files
            getLogger().severe(e.getMessage());
            getLogger().severe("Definitive Towns stops here so no data is overwritten. Repair or restore that file "
                    + "(plugins/DefinitiveTowns/data), then restart the server.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        registerListeners();
        registerCommand();
        startTasks();
        registerHooks();

        for (Player p : Bukkit.getOnlinePlayers()) profiles.handleJoin(p);

        Bukkit.getScheduler().runTask(this, () -> {
            economy.checkOnStartup();
            fleaMarket.matchWaiting();
            if (isEnabled(Feature.NPCS)) npcs.spawnAllLoaded();
        });
        getLogger().info("Definitive Towns " + getDescription().getVersion() + " enabled.");
    }

    @Override
    public void onDisable() {
        stopTasks();
        com.definitivetowns.gui.ForgeMenu.returnAll(); // weapons lying in an open forge go back to their owners
        if (signInput != null) signInput.clearAll(); // no input sign may stay in the world
        if (nameplates != null) nameplates.stop();
        if (staffs != null) staffs.unload();
        if (gear != null) gear.unload();
        if (journeyMap != null) journeyMap.shutdown();
        if (profiles != null) {
            for (Player p : Bukkit.getOnlinePlayers()) profiles.handleQuit(p, false);
        }
        if (towns != null && !storage.locked()) saveAll(false);
        if (storage != null) storage.shutdown();
        getServer().getServicesManager().unregisterAll(this);
        instance = null;
    }

    /** Loads config-driven content: mods scan, custom items, tiers, settlement upgrades, town NPCs. */
    private void loadContent() {
        if (isEnabled(Feature.MOD_SUPPORT)) mods.scan();
        items.load();
        classes.load();
        if (isEnabled(Feature.MAGIC)) staffs.load();
        forge.load();
        gear.load(); // after the staffs: some are made from them
        tiers.load();
        villageUpgrades.load();
        laws.load();
        cropTimer.loadRules();
        townNpcs.load();
        quests.load();
    }

    public void reload() {
        configs.load();
        loadContent();
        stopTasks();
        startTasks();
        for (Player p : Bukkit.getOnlinePlayers()) stats.apply(p, true);
        if (isEnabled(Feature.NPCS)) npcs.refreshLooks();
    }

    public void saveAll(boolean async) {
        towns.save(async);
        claims.save(async);
        cash.save(async);
        if (fleaMarket != null) fleaMarket.save(async);
        npcs.save(async);
        founding.save(async);
        plots.save(async);
        diplomacy.save(async);
        cropTimer.save(async);
        profiles.saveAll(async);
    }

    public boolean isEnabled(Feature feature) {
        return configs.main().getBoolean("modules." + feature.key(), true);
    }

    private void registerListeners() {
        register(new GuiListener());
        register(prompts);
        register(signInput);
        register(new MoneyListener(this));
        if (isEnabled(Feature.CHUNK_SHOP)) register(new ChunkWandListener(this));
        register(new ProfileListener(this));
        if (isEnabled(Feature.LEVELS)) {
            register(new VanillaXpListener(this));
            register(new CombatListener(this));
            register(new XpSourceListener(this));
        }
        if (isEnabled(Feature.CLAIMS)) register(new ClaimProtectionListener(this));
        if (isEnabled(Feature.MOB_SCALING)) register(new MobListener(this));
        if (isEnabled(Feature.MOB_DROPS)) register(new com.definitivetowns.mob.MobDropListener(this));
        if (isEnabled(Feature.NPCS)) {
            register(new NpcListener(this));
            register(new com.definitivetowns.town.TownNpcEggListener(this));
        }
        if (isEnabled(Feature.CUSTOM_HEALTH)) {
            register(new com.definitivetowns.combat.HealthListener(this));
            register(new com.definitivetowns.combat.DamageListener(this));
            itemLore = new com.definitivetowns.combat.ItemLoreListener(this);
            register(itemLore);
        }
        if (isEnabled(Feature.TOWN_UPGRADES)) register(new com.definitivetowns.town.CropGrowthListener(this));
        if (isEnabled(Feature.TIMED_CROPS)) register(new com.definitivetowns.farming.CropTimerListener(this));
        if (isEnabled(Feature.LEVELS)) register(new com.definitivetowns.player.ChatPrefixListener(this));
        if (isEnabled(Feature.MAGIC)) register(new com.definitivetowns.magic.StaffListener(this));
        if (isEnabled(Feature.FORGE)) register(new com.definitivetowns.forge.ForgeListener(this));
        if (isEnabled(Feature.ELEMENTAL_GEAR)) {
            register(new com.definitivetowns.gear.GearCraftListener(this));
            register(new com.definitivetowns.gear.GearCombatListener(this));
            register(new com.definitivetowns.gear.GearToolListener(this));
        }
        if (isEnabled(Feature.QUESTS)) register(new QuestListener(this));
        if (isEnabled(Feature.TOWN_FOUNDING)) register(new FoundingListener(this));
    }

    private void register(Listener listener) {
        getServer().getPluginManager().registerEvents(listener, this);
    }

    private void registerCommand() {
        PluginCommand command = getCommand("definitivetowns");
        if (command == null) {
            getLogger().severe("Command 'definitivetowns' missing from plugin.yml");
            return;
        }
        DtCommand executor = new DtCommand(this);
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }

    private void startTasks() {
        long autosave = configs.main().getLong("storage.autosave-minutes", 5) * 60L * 20L;
        if (autosave > 0) {
            tasks.add(Bukkit.getScheduler().runTaskTimer(this, () -> saveAll(true), autosave, autosave));
        }
        if (isEnabled(Feature.LEVELS)) {
            tasks.add(new PlayerTickTask(this).runTaskTimer(this, 20L, 20L));
            long watch = Math.max(1, Math.min(20, configs.levels().getLong("vanilla-xp.watch-interval-ticks", 5)));
            tasks.add(Bukkit.getScheduler().runTaskTimer(this, () -> {
                for (Player p : Bukkit.getOnlinePlayers()) levels.watch(p);
            }, watch, watch));
        }
        if (isEnabled(Feature.TOWN_UPGRADES)) tasks.add(dividends.start());
        if (isEnabled(Feature.CHUNK_SHOP)) tasks.add(chunkShop.start());
        if (isEnabled(Feature.PLOTS)) tasks.add(plots.start());
        if (isEnabled(Feature.TIMED_CROPS)) tasks.add(cropTimer.start());
        if (isEnabled(Feature.MOB_SCALING)) tasks.add(mobs.startRankEffects());
        if (isEnabled(Feature.LEVELS) && configs.main().getBoolean("nameplates.enabled", true)) tasks.add(nameplates.start());
        if (isEnabled(Feature.JOURNEYMAP)) {
            BukkitTask t = journeyMap.start();
            if (t != null) tasks.add(t);
        }
    }

    private void stopTasks() {
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
    }

    private void registerHooks() {
        getServer().getServicesManager().register(DefinitiveTownsApi.class, new ApiImpl(this), this, ServicePriority.Normal);
        if (isEnabled(Feature.PLACEHOLDERAPI) && getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            if (PapiExpansion.registerSafely(this)) getLogger().info("Registered PlaceholderAPI expansion (%dtowns_...%).");
        }
    }

    // ------------------------------------------------------------------ accessors

    public ConfigManager configs() { return configs; }
    public Messages messages() { return messages; }
    public Platform platform() { return platform; }
    public VersionAdapter compat() { return compat; }
    public Keys keys() { return keys; }
    public Storage storage() { return storage; }
    public EconomyHook economy() { return economy; }
    public ModRegistry mods() { return mods; }
    public CustomItemRegistry items() { return items; }
    public TownManager towns() { return towns; }
    public FoundingService founding() { return founding; }
    public TierService tiers() { return tiers; }
    public TownUpgradeService townUpgrades() { return townUpgrades; }
    public com.definitivetowns.combat.HealthService health() { return health; }
    public com.definitivetowns.combat.DamageService damage() { return damage; }
    public com.definitivetowns.combat.DamageIndicators indicators() { return indicators; }
    public com.definitivetowns.magic.StaffService staffs() { return staffs; }
    public com.definitivetowns.town.CropWatchService cropWatch() { return cropWatch; }
    public com.definitivetowns.farming.CropTimerService cropTimer() { return cropTimer; }
    public com.definitivetowns.player.ClassService classes() { return classes; }
    public com.definitivetowns.town.VillageUpgradeService villageUpgrades() { return villageUpgrades; }
    public com.definitivetowns.town.LawService laws() { return laws; }
    public com.definitivetowns.town.VisitBoostService visitBoosts() { return visitBoosts; }
    public ChunkShopService chunkShop() { return chunkShop; }
    public PlotService plots() { return plots; }
    public DiplomacyService diplomacy() { return diplomacy; }
    public TownNpcService townNpcs() { return townNpcs; }
    public com.definitivetowns.forge.ForgeService forge() { return forge; }
    public com.definitivetowns.gear.ElementalGearService gear() { return gear; }
    /** Burning, poison and freezing from elemental gear. */
    public com.definitivetowns.gear.ElementalStatusService statuses() { return statuses; }
    /** null without custom health */
    public com.definitivetowns.combat.ItemLoreListener itemLore() { return itemLore; }
    public com.definitivetowns.town.NpcShopService npcShop() { return npcShop; }
    public DividendService dividends() { return dividends; }
    public BankService bank() { return bank; }
    public AccountActions accounts() { return accounts; }
    public ChatPrompts prompts() { return prompts; }
    public com.definitivetowns.gui.SignInput signInput() { return signInput; }
    public ClaimManager claims() { return claims; }
    public TreasuryService treasury() { return treasury; }
    public CashService cash() { return cash; }
    public ProfileManager profiles() { return profiles; }
    public LevelService levels() { return levels; }
    public StatService stats() { return stats; }
    public MobScalingService mobs() { return mobs; }
    public com.definitivetowns.market.FleaMarketService fleaMarket() { return fleaMarket; }
    public NpcManager npcs() { return npcs; }
    public QuestManager quests() { return quests; }
    public PlaceholderService placeholders() { return placeholders; }
    public JourneyMapBridge journeyMap() { return journeyMap; }
}
