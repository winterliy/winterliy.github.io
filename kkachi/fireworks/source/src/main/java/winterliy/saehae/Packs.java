package winterliy.saehae;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

/** Hands a film's sound to everyone watching, over a small web server of its own. */
final class Packs implements Listener {
    /** Steps on the way to a final answer. */
    private static final Set<PlayerResourcePackStatusEvent.Status> PASSING = Set.of(
        PlayerResourcePackStatusEvent.Status.ACCEPTED, PlayerResourcePackStatusEvent.Status.DOWNLOADED);

    private final Saehae plugin;
    private final Map<String, Path> served = new ConcurrentHashMap<>();
    /** Who already has which pack. A client keeps it until it leaves. */
    private final Map<UUID, Set<UUID>> loaded = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> waiting = new ConcurrentHashMap<>();
    private HttpServer web;
    private ExecutorService pool;

    Packs(Saehae plugin) {
        this.plugin = plugin;
    }

    /** Sends the pack to those who lack it. */
    void send(Path file, Collection<Player> audience) throws IOException {
        String hash = sha1(file);
        UUID id = UUID.nameUUIDFromBytes(hash.getBytes());
        int port = start();
        served.put("/" + hash + ".zip", file);
        waiting.clear();
        for (Player player : audience) {
            if (loaded.getOrDefault(player.getUniqueId(), Set.of()).contains(id)) continue;
            waiting.put(player.getUniqueId(), id);
            player.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                .packs(ResourcePackInfo.resourcePackInfo(id, URI.create(base(player, port) + "/" + hash + ".zip"), hash))
                .prompt(Component.text("드론 상영의 소리를 들려드립니다."))
                .replace(false).required(false).build());
        }
    }

    boolean settled() {
        return waiting.isEmpty();
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent event) {
        UUID who = event.getPlayer().getUniqueId();
        if (PASSING.contains(event.getStatus()) || !waiting.remove(who, event.getID())) return;
        switch (event.getStatus()) {
            case SUCCESSFULLY_LOADED -> loaded.computeIfAbsent(who, k -> new HashSet<>()).add(event.getID());
            case DECLINED -> event.getPlayer().sendMessage(
                "소리 팩을 거절해서 화면만 나옵니다. 서버 목록에서 이 서버를 편집해 '서버 리소스 팩'을 켜면 들을 수 있습니다.");
            default -> {
                event.getPlayer().sendMessage("소리를 받지 못해 화면만 나옵니다.");
                plugin.getLogger().warning(event.getPlayer().getName() + ": 소리 팩 " + event.getStatus()
                    + ". 밖에서 접속했다면 TCP " + plugin.getConfig().getInt("pack-port") + " 포트도 열어야 합니다.");
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        loaded.remove(event.getPlayer().getUniqueId());
        waiting.remove(event.getPlayer().getUniqueId());
    }

    void stop() {
        if (web != null) web.stop(0);
        if (pool != null) pool.shutdownNow();
    }

    /** The address the player joined with is the one that reaches this machine. */
    private String base(Player player, int port) {
        String fixed = plugin.getConfig().getString("pack-url", "");
        if (!fixed.isBlank()) return fixed.replaceFirst("/+$", "");
        InetSocketAddress joined = player.getVirtualHost();
        String host = joined == null ? "127.0.0.1" : joined.getHostString().replaceFirst("\\.$", "");
        return "http://" + (host.contains(":") ? "[" + host + "]" : host) + ":" + port;
    }

    private int start() throws IOException {
        if (web == null) {
            HttpServer server = HttpServer.create(new InetSocketAddress(plugin.getConfig().getInt("pack-port")), 0);
            pool = Executors.newFixedThreadPool(4, Thread.ofPlatform().daemon().name("saehae-pack-", 0).factory());
            server.setExecutor(pool);
            server.createContext("/", exchange -> {
                try (exchange) {
                    Path file = served.get(exchange.getRequestURI().getPath());
                    if (file == null || !exchange.getRequestMethod().equals("GET")) {
                        exchange.sendResponseHeaders(404, -1);
                        return;
                    }
                    exchange.getResponseHeaders().set("Content-Type", "application/zip");
                    exchange.sendResponseHeaders(200, Files.size(file));
                    Files.copy(file, exchange.getResponseBody());
                }
            });
            server.start();
            web = server;
        }
        return web.getAddress().getPort();
    }

    private static String sha1(Path file) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
