package br.survival;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.*;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public class TravaSurvival extends JavaPlugin implements Listener {
    private NamespacedKey mestreKey, elytraKey, molduraKey;

    private Eventos eventos;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        mestreKey = new NamespacedKey(this, "olho_mestre");
        elytraKey = new NamespacedKey(this, "elytra");
        molduraKey = new NamespacedKey(this, "moldura_de_jogador");
        receitas();
        getServer().getPluginManager().registerEvents(this, this);
        eventos = new Eventos(this);
        getServer().getPluginManager().registerEvents(eventos, this);
    }

    private void receitas() {
        ItemStack olho = new ItemStack(Material.ENDER_EYE);
        ItemMeta meta = olho.getItemMeta();
        meta.displayName(Component.text("Olho Mestre", NamedTextColor.LIGHT_PURPLE));
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(mestreKey, PersistentDataType.BOOLEAN, true);
        olho.setItemMeta(meta);

        ShapedRecipe mestre = new ShapedRecipe(mestreKey, olho);
        mestre.shape("SBG", "NPT", "IEW");
        mestre.setIngredient('S', Material.TURTLE_SCUTE);
        mestre.setIngredient('B', Material.BLAZE_POWDER);
        mestre.setIngredient('G', Material.GHAST_TEAR);
        mestre.setIngredient('N', Material.NETHER_STAR);
        mestre.setIngredient('P', Material.ENDER_PEARL);
        mestre.setIngredient('T', Material.TOTEM_OF_UNDYING);
        mestre.setIngredient('I', Material.NETHERITE_INGOT);
        mestre.setIngredient('E', Material.ECHO_SHARD);
        mestre.setIngredient('W', Material.WIND_CHARGE);
        getServer().addRecipe(mestre);

        ShapedRecipe elytra = new ShapedRecipe(elytraKey, new ItemStack(Material.ELYTRA));
        elytra.shape("MNM", "MCM", "M M");
        elytra.setIngredient('M', Material.PHANTOM_MEMBRANE);
        elytra.setIngredient('N', Material.NETHER_STAR);
        elytra.setIngredient('C', Material.SCULK_CATALYST);
        getServer().addRecipe(elytra);
    }

    @EventHandler
    public void entrou(PlayerJoinEvent e) {
        e.getPlayer().discoverRecipe(mestreKey);
        e.getPlayer().discoverRecipe(elytraKey);
    }

    // ---------- datas ----------
    private ZonedDateTime abertura(String chave) {
        return LocalDate.parse(getConfig().getString("inicio"))
                .plusDays(getConfig().getInt(chave) - 1L)
                .atStartOfDay(ZoneId.of(getConfig().getString("fuso")));
    }

    private boolean aberto(String chave) {
        return !ZonedDateTime.now().isBefore(abertura(chave));
    }

    private String quando(String chave) {
        return abertura(chave).format(DateTimeFormatter.ofPattern("dd/MM 'às' HH:mm"));
    }

    private void aviso(Player p, String texto) {
        p.sendActionBar(Component.text(texto, NamedTextColor.RED));
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] args) {
        if (eventos.comando(s, args)) return true;
        s.sendMessage("Nether: " + quando("dia-nether") + " | End: " + quando("dia-end"));
        return true;
    }

    // ---------- Nether e End ----------
    private String bloqueio(Location destino) {
        if (destino == null || destino.getWorld() == null) return null;
        World.Environment amb = destino.getWorld().getEnvironment();
        if (amb == World.Environment.NETHER && !aberto("dia-nether")) return "dia-nether";
        if (amb == World.Environment.THE_END && !aberto("dia-end")) return "dia-end";
        return null;
    }

    private void checar(PlayerTeleportEvent e) {
        String chave = bloqueio(e.getTo());
        if (chave == null || e.getPlayer().hasPermission("travasurvival.bypass")) return;
        e.setCancelled(true);
        aviso(e.getPlayer(), "Fechado até " + quando(chave));
    }

    @EventHandler(ignoreCancelled = true)
    public void teleporte(PlayerTeleportEvent e) { checar(e); }

    @EventHandler(ignoreCancelled = true)
    public void portal(PlayerPortalEvent e) { checar(e); }

    @EventHandler(ignoreCancelled = true)
    public void entidadePortal(EntityPortalEvent e) {
        if (bloqueio(e.getTo()) != null) e.setCancelled(true);
    }

    // ---------- Olho Mestre ----------
    private boolean ehMestre(ItemStack i) {
        return i != null && i.hasItemMeta()
                && i.getItemMeta().getPersistentDataContainer().has(mestreKey);
    }

    @EventHandler
    public void usarOlho(PlayerInteractEvent e) {
        ItemStack item = e.getItem();
        if (item == null || item.getType() != Material.ENDER_EYE) return;
        Block b = e.getClickedBlock();
        boolean naMoldura = e.getAction() == Action.RIGHT_CLICK_BLOCK
                && b != null && b.getType() == Material.END_PORTAL_FRAME;

        if (!naMoldura) {
            // o Mestre não pode ser arremessado
            if (ehMestre(item) && e.getAction().isRightClick()) e.setUseItemInHand(Event.Result.DENY);
            return;
        }
        if (((org.bukkit.block.data.type.EndPortalFrame) b.getBlockData()).hasEye()) return;

        if (!aberto("dia-end")) {
            e.setCancelled(true);
            aviso(e.getPlayer(), "O portal só abre em " + quando("dia-end"));
        } else if (!getConfig().getBoolean("portal-liberado")) {
            if (!ehMestre(item)) {
                e.setCancelled(true);
                aviso(e.getPlayer(), "Coloque o Olho Mestre primeiro");
            } else {
                getConfig().set("portal-liberado", true);
                saveConfig();
                getServer().broadcast(Component.text(
                        e.getPlayer().getName() + " colocou o Olho Mestre!", NamedTextColor.LIGHT_PURPLE));
            }
        }
    }

    // impede gastar o Mestre em outra receita (baú do ender, cristal etc.)
    @EventHandler
    public void craft(PrepareItemCraftEvent e) {
        if (Arrays.stream(e.getInventory().getMatrix()).anyMatch(this::ehMestre))
            e.getInventory().setResult(null);
    }

    // ---------- elytra fora dos navios do End ----------
    private void limpar(Entity en) {
        if (en instanceof ItemFrame f
                && f.getWorld().getEnvironment() == World.Environment.THE_END
                && !f.getPersistentDataContainer().has(molduraKey)
                && f.getItem().getType() == Material.ELYTRA)
            f.setItem(null);
    }

    @EventHandler
    public void carregou(EntitiesLoadEvent e) { e.getEntities().forEach(this::limpar); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void bateu(EntityDamageEvent e) { limpar(e.getEntity()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void quebrou(HangingBreakEvent e) { limpar(e.getEntity()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void clicou(PlayerInteractEntityEvent e) { limpar(e.getRightClicked()); }

    @EventHandler(ignoreCancelled = true)
    public void colocouMoldura(HangingPlaceEvent e) {
        e.getEntity().getPersistentDataContainer().set(molduraKey, PersistentDataType.BOOLEAN, true);
    }
}
