package br.survival;

import java.time.*;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.block.Block;
import org.bukkit.boss.DragonBattle;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

class Eventos implements Listener {
    private final TravaSurvival p;
    private final NamespacedKey forte, fantasma;
    private boolean lua;
    private int segundos;

    Eventos(TravaSurvival p) {
        this.p = p;
        forte = new NamespacedKey(p, "dragao_forte");
        fantasma = new NamespacedKey(p, "fantasma_dragao");
        Bukkit.getScheduler().runTaskTimer(p, this::tique, 20L, 20L);
    }

    private void anunciar(String texto) {
        Bukkit.broadcast(Component.text(texto, NamedTextColor.LIGHT_PURPLE));
    }

    private void tique() {
        segundos++;
        for (World w : Bukkit.getWorlds()) {
            if (w.getEnvironment() == World.Environment.THE_END) dragao(w);
            if (w.getEnvironment() == World.Environment.NORMAL) luaDeSangue(w);
        }
    }

    // ---------- dragão ----------
    private void dragao(World w) {
        for (EnderDragon d : w.getEntitiesByClass(EnderDragon.class)) {
            if (d.isDead() || d.getHealth() <= 0) continue;
            if (!d.getPersistentDataContainer().has(forte)) {
                double vida = Math.min(1024, 200 + p.getConfig().getInt("vida-por-jogador")
                        * Bukkit.getOnlinePlayers().size());
                d.getAttribute(Attribute.MAX_HEALTH).setBaseValue(vida);
                d.setHealth(vida);
                d.getPersistentDataContainer().set(forte, PersistentDataType.BOOLEAN, true);
            }
            if (segundos % 20 == 0) fantasmas(w);
            return;
        }
        renascer(w);
    }

    private void fantasmas(World w) {
        List<Player> perto = w.getPlayers().stream()
                .filter(j -> j.getGameMode() == GameMode.SURVIVAL)
                .filter(j -> Math.hypot(j.getX(), j.getZ()) < 200).toList();
        long vivos = w.getEntitiesByClass(Phantom.class).stream()
                .filter(f -> f.getPersistentDataContainer().has(fantasma)).count();
        if (perto.isEmpty() || vivos >= 8) return;
        Player alvo = perto.get(ThreadLocalRandom.current().nextInt(perto.size()));
        for (int i = 0; i < 2; i++) {
            Phantom f = w.spawn(alvo.getLocation().add(i * 3, 15, 0), Phantom.class);
            f.getPersistentDataContainer().set(fantasma, PersistentDataType.BOOLEAN, true);
            f.setTarget(alvo);
        }
    }

    private void renascer(World w) {
        long hora = p.getConfig().getLong("proximo-dragao");
        DragonBattle b = w.getEnderDragonBattle();
        if (hora == 0 || System.currentTimeMillis() < hora || b == null || w.getPlayers().isEmpty()) return;
        Location portal = b.getEndPortalLocation();
        if (portal == null || b.getRespawnPhase() != DragonBattle.RespawnPhase.NONE) return;
        if (!w.isChunkLoaded(0, 0)) return;
        int[][] lados = {{3, 0}, {-3, 0}, {0, 3}, {0, -3}};
        for (int[] l : lados) {
            Location c = portal.clone().add(l[0] + 0.5, 1, l[1] + 0.5);
            if (c.getNearbyEntitiesByType(EnderCrystal.class, 1).isEmpty())
                w.spawn(c, EnderCrystal.class, e -> e.setShowingBottom(false));
        }
        b.initiateRespawn();
        p.getConfig().set("proximo-dragao", 0L);
        p.saveConfig();
        anunciar("O Dragão está renascendo!");
    }

    @EventHandler
    public void morreu(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof EnderDragon d)) return;
        World w = d.getWorld();
        p.getConfig().set("proximo-dragao", System.currentTimeMillis()
                + p.getConfig().getLong("horas-renascimento") * 3_600_000L);
        p.saveConfig();
        anunciar("O Dragão caiu! Ele volta em " + p.getConfig().getInt("horas-renascimento") + " horas.");
        Bukkit.getScheduler().runTaskLater(p, () -> trofeu(w), 300L);

        ItemStack livro = p.getConfig().getItemStack("livro-voo");
        Player dono = d.getKiller();
        if (dono == null && !w.getPlayers().isEmpty()) dono = w.getPlayers().get(0);
        if (livro == null) {
            p.getLogger().warning("Livro de voo não salvo. Use /trava salvarlivro");
        } else if (dono != null
                && ThreadLocalRandom.current().nextDouble() < p.getConfig().getDouble("chance-livro")) {
            dono.getInventory().addItem(livro.clone()).values()
                    .forEach(sobra -> w.getPlayers().get(0).getWorld()
                            .dropItem(w.getPlayers().get(0).getLocation(), sobra));
            anunciar(dono.getName() + " conseguiu o livro de voo!");
        }
    }

    // ---------- troféu ----------
    private void trofeu(World end) {
        Location destino = p.getConfig().getLocation("trofeu");
        DragonBattle b = end.getEnderDragonBattle();
        if (destino == null || b == null || b.getEndPortalLocation() == null) return;
        Location base = b.getEndPortalLocation();
        for (int y = 0; y < 12; y++) {
            Block bl = base.clone().add(0, y, 0).getBlock();
            if (bl.getType() == Material.DRAGON_EGG) {
                bl.setType(Material.AIR);
                destino.getBlock().setType(Material.DRAGON_EGG);
                anunciar("O ovo do Dragão agora está no spawn!");
                return;
            }
        }
    }

    private boolean ehTrofeu(Block b) {
        Location t = p.getConfig().getLocation("trofeu");
        return b != null && b.getType() == Material.DRAGON_EGG && t != null && t.getBlock().equals(b);
    }

    @EventHandler
    public void tocarOvo(PlayerInteractEvent e) {
        if (ehTrofeu(e.getClickedBlock())) e.setCancelled(true);
    }

    @EventHandler
    public void quebrarOvo(BlockBreakEvent e) {
        if (ehTrofeu(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler
    public void explodirOvo(EntityExplodeEvent e) { e.blockList().removeIf(this::ehTrofeu); }

    // ---------- lua de sangue ----------
    private void luaDeSangue(World w) {
        DayOfWeek hoje = LocalDate.now(ZoneId.of(p.getConfig().getString("fuso"))).getDayOfWeek();
        boolean noite = w.getTime() >= 13000 && w.getTime() < 23000;
        boolean agora = noite && hoje.name().equals(p.getConfig().getString("dia-lua"));
        if (agora && !lua) anunciar("A Lua de Sangue nasceu!");
        lua = agora;
    }

    @EventHandler(ignoreCancelled = true)
    public void nasceu(CreatureSpawnEvent e) {
        if (!lua || !(e.getEntity() instanceof Monster m)
                || m.getWorld().getEnvironment() != World.Environment.NORMAL) return;
        multiplicar(m, Attribute.MAX_HEALTH);
        multiplicar(m, Attribute.ATTACK_DAMAGE);
        m.setHealth(m.getAttribute(Attribute.MAX_HEALTH).getValue());
    }

    private void multiplicar(LivingEntity m, Attribute a) {
        AttributeInstance i = m.getAttribute(a);
        if (i != null) i.setBaseValue(i.getBaseValue() * 1.5);
    }

    @EventHandler
    public void loot(EntityDeathEvent e) {
        if (!lua || !(e.getEntity() instanceof Monster m) || m.getKiller() == null) return;
        e.setDroppedExp(e.getDroppedExp() * 2);
        if (ThreadLocalRandom.current().nextDouble() < 0.05)
            e.getDrops().add(new ItemStack(Material.DIAMOND));
    }

    @EventHandler
    public void dormir(PlayerBedEnterEvent e) {
        if (lua) e.setCancelled(true);
    }

    // ---------- comandos de admin ----------
    boolean comando(CommandSender s, String[] args) {
        if (args.length == 0 || !s.isOp() || !(s instanceof Player j)) return false;
        if (args[0].equalsIgnoreCase("trofeu")) {
            p.getConfig().set("trofeu", j.getLocation().getBlock().getLocation());
            s.sendMessage("Lugar do troféu salvo.");
        } else if (args[0].equalsIgnoreCase("salvarlivro")) {
            ItemStack mao = j.getInventory().getItemInMainHand();
            if (mao.getType() != Material.ENCHANTED_BOOK) {
                s.sendMessage("Segure o livro encantado na mão.");
                return true;
            }
            p.getConfig().set("livro-voo", mao.clone());
            s.sendMessage("Livro salvo.");
        } else return false;
        p.saveConfig();
        return true;
    }
}
