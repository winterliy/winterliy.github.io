package winterliy.saehae;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/** One command, one show. Nothing is placed in the world and every drone is removed afterwards. */
public final class Saehae extends JavaPlugin {
    private static final int DISTANCE = 48;
    private static final int ALTITUDE = 30;
    private static final double SPACING = 1.5;
    private static final int FLIGHT = 50;
    private static final int COUNTDOWN = 60;
    private static final int HOLD = 140;
    private static final Color[] COLORS = {
        Color.fromRGB(0xF0712C), Color.fromRGB(0xFFFFFF), Color.fromRGB(0x8DD0F0), Color.fromRGB(0xFFD34D)
    };

    /** Whatever is in the sky right now. */
    interface Running { void finish(); }

    private record Pixel(double x, double y, Material block) {}

    private final List<List<Pixel>> shapes = new ArrayList<>();
    private final Packs packs = new Packs(this);
    private Running show;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(packs, this);
        try {
            Files.createDirectories(shows());
        } catch (IOException e) {
            getLogger().warning("shows: " + e.getMessage());
        }
        try (var in = new BufferedReader(new InputStreamReader(getResource("shapes.txt"), StandardCharsets.UTF_8))) {
            List<String> rows = new ArrayList<>();
            for (String line; (line = in.readLine()) != null; ) {
                if (line.isBlank()) {
                    shapes.add(parse(rows));
                    rows.clear();
                } else if (!line.startsWith("#")) {
                    rows.add(line);
                }
            }
            if (!rows.isEmpty()) shapes.add(parse(rows));
        } catch (IOException e) {
            throw new IllegalStateException("shapes.txt", e);
        }
    }

    @Override
    public void onDisable() {
        if (show != null) show.finish();
        packs.stop();
    }

    private static List<Pixel> parse(List<String> rows) {
        List<Pixel> out = new ArrayList<>();
        int width = rows.stream().mapToInt(String::length).max().orElse(0);
        for (int r = 0; r < rows.size(); r++) {
            for (int c = 0; c < rows.get(r).length(); c++) {
                Material block = switch (rows.get(r).charAt(c)) {
                    case 'W' -> Material.WHITE_CONCRETE;
                    case 'O' -> Material.ORANGE_CONCRETE;
                    case 'Y' -> Material.YELLOW_CONCRETE;
                    case 'B' -> Material.LIGHT_BLUE_CONCRETE;
                    case 'N' -> Material.BLUE_CONCRETE;
                    case 'G' -> Material.LIME_CONCRETE;
                    default -> null;
                };
                if (block != null) out.add(new Pixel(c - (width - 1) / 2.0, (rows.size() - 1) / 2.0 - r, block));
            }
        }
        return out;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("stop")) {
            if (show == null) {
                sender.sendMessage("진행 중인 불꽃놀이가 없습니다.");
            } else {
                show.finish();
                sender.sendMessage("불꽃놀이를 멈췄습니다.");
            }
            return true;
        }
        if (args.length > 1) return false;
        if (show != null) {
            sender.sendMessage("이미 진행 중입니다. /saehae stop 으로 멈출 수 있습니다.");
            return true;
        }
        Location from;
        if (sender instanceof Player player) {
            from = player.getLocation();
        } else {
            from = getServer().getWorlds().getFirst().getSpawnLocation();
        }
        if (args.length == 1) return play(sender, from, args[0].toLowerCase(Locale.ROOT));
        if (from.getY() + ALTITUDE + 15 > from.getWorld().getMaxHeight()) {
            sender.sendMessage("너무 높은 곳입니다. 조금 내려가서 다시 해 주세요.");
            return true;
        }
        Show started = new Show(from);
        show = started;
        started.runTaskTimer(this, 0, 1);
        sender.sendMessage(from.getWorld().isDayTime()
            ? "시작합니다. 밤에 더 잘 보입니다: /time set midnight"
            : "시작합니다. 앞쪽 하늘을 보세요.");
        return true;
    }

    private boolean play(CommandSender sender, Location from, String name) {
        if (!name.matches("[a-z0-9_-]{1,40}")) {
            sender.sendMessage("이름에는 영문 소문자, 숫자, -, _ 만 쓸 수 있습니다.");
            return true;
        }
        Film film;
        try (InputStream in = open(name)) {
            if (in == null) {
                sender.sendMessage("'" + name + "' 상영 파일이 없습니다. 영상을 convert.py로 바꿔 plugins/Saehae/shows/"
                    + name + ".saehae 에 넣어 주세요.");
                sender.sendMessage("방법: https://winterliy.github.io/kkachi/fireworks/#film");
                return true;
            }
            film = Film.read(in);
        } catch (IOException e) {
            getLogger().warning(name + ".saehae: " + e.getMessage());
            sender.sendMessage("'" + name + "' 상영 파일을 읽지 못했습니다. 다시 변환해 주세요.");
            return true;
        }
        if (from.getY() + film.height() + 10 > from.getWorld().getMaxHeight()) {
            sender.sendMessage("너무 높은 곳입니다. 조금 내려가서 다시 해 주세요.");
            return true;
        }
        Path sound = shows().resolve(name + "-sound.zip");
        if (film.notes().length == 0) {
            if (Files.isRegularFile(sound)) {
                try {
                    packs.send(sound, from.getNearbyPlayers(Screen.RANGE));
                } catch (IOException e) {
                    getLogger().warning("소리 팩을 보낼 수 없습니다 (pack-port " + getConfig().getInt("pack-port") + "): " + e.getMessage());
                    sender.sendMessage("소리 팩을 보내지 못해 화면만 나옵니다. 서버 기록을 확인해 주세요.");
                }
            } else {
                sender.sendMessage("shows 폴더에 " + name + "-sound.zip 이 없어 소리는 나오지 않습니다.");
            }
        }
        Screen screen = new Screen(from, film, name, packs::settled, () -> show = null);
        show = screen;
        screen.runTaskTimer(this, 0, 1);
        sender.sendMessage("'" + name + "' 상영을 시작합니다. " + film.width() * film.height() + "대, "
            + film.frames().length / film.fps() + "초. 앞쪽 하늘을 보세요.");
        return true;
    }

    /** A file in the shows folder wins over the one built into the jar. */
    private InputStream open(String name) throws IOException {
        Path file = shows().resolve(name + ".saehae");
        return Files.isRegularFile(file) ? Files.newInputStream(file) : getResource("shows/" + name + ".saehae");
    }

    private Path shows() {
        return getDataFolder().toPath().resolve("shows");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) return List.of();
        Set<String> names = new TreeSet<>(List.of("stop", "kkachi"));
        try (var files = Files.newDirectoryStream(shows(), "*.saehae")) {
            files.forEach(f -> names.add(f.getFileName().toString().replaceFirst("\\.saehae$", "")));
        } catch (IOException ignored) {
            // The folder is made on start; without it there is nothing more to suggest.
        }
        return names.stream().filter(n -> n.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }

    static BlockFace nearest(float yaw) {
        BlockFace[] faces = {BlockFace.SOUTH, BlockFace.WEST, BlockFace.NORTH, BlockFace.EAST};
        return faces[Math.floorMod(Math.round(yaw / 90f), 4)];
    }

    static BlockDisplay drone(Location pad, int flight) {
        return pad.getWorld().spawn(pad, BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(Material.WHITE_CONCRETE.createBlockData());
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(4);
            d.setTeleportDuration(flight);
            d.setTransformation(new Transformation(
                new Vector3f(-.45f), new AxisAngle4f(), new Vector3f(.9f), new AxisAngle4f()));
        });
    }

    private final class Show extends BukkitRunnable implements Running {
        private final World world;
        private final Location from;
        private final Vector ahead;
        private final Vector right;
        private final Location center;
        private final List<BlockDisplay> drones = new ArrayList<>();
        private int tick;

        Show(Location from) {
            this.from = from;
            world = from.getWorld();
            BlockFace face = nearest(from.getYaw());
            ahead = face.getDirection();
            right = new Vector(-ahead.getZ(), 0, ahead.getX());
            center = from.clone().add(ahead.clone().multiply(DISTANCE)).add(0, ALTITUDE, 0);
            center.setYaw(0);
            center.setPitch(0);
        }

        @Override
        public void run() {
            int step = FLIGHT + HOLD;
            int shaped = tick - COUNTDOWN;
            if (tick < COUNTDOWN && tick % 20 == 0) title(String.valueOf(3 - tick / 20), "", 900);
            if (tick == 0) launch();
            if (shaped >= 0 && shaped % step == 0) {
                int index = shaped / step;
                if (index < shapes.size()) {
                    form(shapes.get(index));
                } else if (index == shapes.size()) {
                    form(shapes.getFirst());
                }
            }
            if (shaped == FLIGHT) title("2027", "새해 복 많이 받으세요", 3500);
            if (shaped > FLIGHT && shaped < shapes.size() * step && tick % 12 == 0) rocket();
            int last = shapes.size() * step + FLIGHT + 40;
            if (shaped == last) burst();
            if (shaped > last && shaped < last + 80 && tick % 3 == 0) rocket();
            if (shaped >= last + 120) finish();
            tick++;
        }

        private void launch() {
            int count = shapes.stream().mapToInt(List::size).max().orElse(0);
            for (int i = 0; i < count; i++) {
                Location pad = at((i % 20 - 9.5) * SPACING, 0).subtract(0, ALTITUDE - 2 - i / 20, 0);
                drones.add(drone(pad, FLIGHT));
            }
        }

        private void form(List<Pixel> shape) {
            for (int i = 0; i < drones.size(); i++) {
                Pixel p = shape.get(i % shape.size());
                BlockDisplay drone = drones.get(i);
                drone.setBlock(p.block().createBlockData());
                drone.teleport(at(p.x() * SPACING, p.y() * SPACING));
            }
        }

        private Location at(double x, double y) {
            return center.clone().add(right.clone().multiply(x)).add(0, y, 0);
        }

        private void rocket() {
            var random = ThreadLocalRandom.current();
            double side = random.nextDouble(22, 34) * (random.nextBoolean() ? 1 : -1);
            explode(at(side, random.nextDouble(-6, 12)), true);
        }

        private void burst() {
            for (int i = 0; i < drones.size(); i += 5) explode(drones.get(i).getLocation(), false);
            drones.forEach(BlockDisplay::remove);
            drones.clear();
        }

        private void explode(Location where, boolean big) {
            var random = ThreadLocalRandom.current();
            Firework rocket = world.spawn(where, Firework.class, f -> {
                f.setPersistent(false);
                var meta = f.getFireworkMeta();
                meta.addEffect(FireworkEffect.builder()
                    .with(big ? FireworkEffect.Type.BALL_LARGE : FireworkEffect.Type.BURST)
                    .withColor(COLORS[random.nextInt(COLORS.length)])
                    .withFade(COLORS[random.nextInt(COLORS.length)])
                    .flicker(big).trail(big).build());
                f.setFireworkMeta(meta);
            });
            rocket.setTicksToDetonate(1);
        }

        private void title(String main, String sub, long stay) {
            var title = Title.title(
                Component.text(main, TextColor.color(0xF0712C)), Component.text(sub),
                Title.Times.times(Duration.ofMillis(50), Duration.ofMillis(stay), Duration.ofMillis(300)));
            from.getNearbyPlayers(128).forEach(p -> p.showTitle(title));
        }

        @Override
        public void finish() {
            cancel();
            drones.forEach(BlockDisplay::remove);
            drones.clear();
            show = null;
        }
    }
}
