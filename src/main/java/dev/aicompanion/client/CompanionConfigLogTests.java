package dev.aicompanion.client;

import com.mojang.logging.LogUtils;
import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.nio.file.Files;
import java.nio.file.Path;

/** NeoForge's config loader must not write a key it could not read into latest.log, a crash report or the screen. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionConfigLogTests {
    /** NeoForge's config loader writes the value it could not read into latest.log: a key typed into the settings file without quotes. */
    @GameTest(template = "empty")
    public static void aKeyWithoutQuotesInTheSettingsFileStaysOutOfTheLog(GameTestHelper h) throws Exception {
        var lines = new java.util.concurrent.ConcurrentLinkedQueue<String>();
        var log = ((LoggerContext) LogManager.getContext(LogUtils.class.getClassLoader(), false)).getRootLogger();
        var ear = new AbstractAppender("aicompanion-key-test", null, null, true, Property.EMPTY_ARRAY) {
            @Override public void append(LogEvent event) { lines.add(event.getMessage().getFormattedMessage() + " " + event.getThrown()); }
        };
        ear.start();
        log.addAppender(ear);
        try {
            // No quotes, only the first one, and a word the loader takes for «true».
            for (String typed : new String[]{"sk-or-v1-secret", "'sk-or-v1-secret", "token-secret"}) {
                Path folder = Files.createTempDirectory("aicompanion-settings-");
                folder.toFile().deleteOnExit();
                var loader = new ConfigTracker();
                // The whole path as the name: the folder of the game, where a real key may lie, is not touched.
                var settings = settings(loader, folder, folder.resolve("aicompanion-client.toml").toString(), typed);
                settings(loader, folder, "another-client.toml", "another-value");
                loader.loadConfigs(ModConfig.Type.CLIENT, folder);
                String restored = settings.get();
                loader.unloadConfigs(ModConfig.Type.CLIENT);
                try (var files = Files.list(folder)) { files.forEach(file -> file.toFile().deleteOnExit()); }
                String leak = lines.stream().filter(line -> line.contains("secret")).findFirst().orElse("");
                h.assertTrue(leak.isEmpty(), "The key is in the log: " + leak);
                h.assertTrue(lines.stream().anyMatch(line -> line.contains("aicompanion-client.toml could not be read")), "The log does not say that the settings were lost");
                h.assertTrue(lines.stream().anyMatch(line -> line.contains("another-client.toml") && line.contains("another-value")), "The line about the settings of another mod is gone");
                h.assertTrue(restored.isEmpty() && Files.readString(folder.resolve("aicompanion-client-1.toml.bak")).contains(typed), "The loader's own work was changed");
                lines.clear();
            }
        } finally { log.removeAppender(ear); }
        h.succeed();
    }

    /** The loader deletes the unreadable file. When it cannot, its own exception carries the value into the crash report and onto the error screen. */
    @GameTest(template = "empty")
    public static void aSettingsFileThatCannotBeReplacedKeepsTheKeyOutOfTheCrash(GameTestHelper h) throws Exception {
        for (boolean held : new boolean[]{false, true}) {
            Path folder = Files.createTempDirectory("aicompanion-settings-"), file = folder.resolve("aicompanion-client.toml");
            var loader = new ConfigTracker();
            // The whole path as the name: the folder of the game, where a real key may lie, is not touched.
            var settings = settings(loader, folder, file.toString(), "sk-or-v1-secret");
            // Read-only, as after «my settings keep being reset»; then open in a program that lets nobody delete it (Windows), in a closed folder (Linux).
            if (!held) file.toFile().setReadOnly();
            // Five former backups, read-only as the files they were copied from: the loader cannot drop the oldest and then copies nothing.
            for (int i = 1; !held && i <= 5; i++) {
                Path former = folder.resolve("aicompanion-client-" + i + ".toml.bak");
                Files.writeString(former, "former");
                former.toFile().setReadOnly();
            }
            try (var program = held ? new java.io.RandomAccessFile(file.toFile(), "r") : null) {
                if (held) folder.toFile().setWritable(false);
                var crash = new java.io.StringWriter();
                try {
                    loader.loadConfigs(ModConfig.Type.CLIENT, folder);
                    h.assertTrue(settings.get().isEmpty(), "The settings were not reset");
                } catch (RuntimeException failed) { failed.printStackTrace(new java.io.PrintWriter(crash)); }
                h.assertFalse(crash.toString().contains("secret"), "The key is in the crash report: " + crash.toString().lines().filter(line -> line.contains("secret")).findFirst().orElse(""));
                h.assertTrue(held || crash.toString().isEmpty(), "A read-only file stops the game: " + crash);
                h.assertTrue(crash.toString().isEmpty() || crash.toString().contains("aicompanion-client.toml"), "The crash does not name the file: " + crash);
                h.assertTrue(held || Files.readString(folder.resolve("aicompanion-client-1.toml.bak")).contains("sk-or-v1-secret"), "The settings were reset with no copy of them");
            } finally {
                folder.toFile().setWritable(true);
                forget(loader, folder);
            }
        }
        h.succeed();
    }

    /** A backup the loader cannot move along stops all its copying, and it deletes the file after that. */
    @GameTest(template = "empty")
    public static void aHeldBackupDoesNotCostTheSettings(GameTestHelper h) throws Exception {
        Path folder = Files.createTempDirectory("aicompanion-settings-"), former = folder.resolve("aicompanion-client-2.toml.bak");
        var loader = new ConfigTracker();
        settings(loader, folder, folder.resolve("aicompanion-client.toml").toString(), "sk-or-v1-secret");
        Files.writeString(former, "former");
        try (var program = new java.io.RandomAccessFile(former.toFile(), "r")) {
            String crash = load(loader, folder);
            h.assertTrue(kept(folder), "The settings are gone: " + crash);
            h.assertFalse(crash.contains("secret"), "The key is in the crash report");
        } finally { forget(loader, folder); }
        h.succeed();
    }

    /** The check moves each file aside and back. What a former check left under that name may be the only copy of the settings. */
    @GameTest(template = "empty")
    public static void aCopyLeftByAFormerCheckIsNotWrittenOver(GameTestHelper h) throws Exception {
        Path folder = Files.createTempDirectory("aicompanion-settings-");
        var loader = new ConfigTracker();
        settings(loader, folder, folder.resolve("aicompanion-client.toml").toString(), "sk-or-v1-secret");
        byte[] typed = Files.readAllBytes(folder.resolve("aicompanion-client.toml"));
        Files.writeString(folder.resolve("aicompanion-client-1.toml.bak"), "former backup");
        String[] left = {"aicompanion-client.toml.tmp", "aicompanion-client.toml-2.tmp", "aicompanion-client-1.toml.bak.tmp"};
        for (String name : left) Files.writeString(folder.resolve(name), "copy in " + name);
        try {
            String crash = load(loader, folder);
            h.assertTrue(crash.isEmpty(), "The game stopped: " + crash);
            for (String name : left) {
                h.assertTrue(Files.exists(folder.resolve(name)) && Files.readString(folder.resolve(name)).equals("copy in " + name), "The former copy is lost: " + name);
            }
            h.assertTrue(java.util.Arrays.equals(typed, Files.readAllBytes(folder.resolve("aicompanion-client-1.toml.bak"))), "The settings are not in the backup as they were");
            h.assertTrue(Files.readString(folder.resolve("aicompanion-client-2.toml.bak")).equals("former backup"), "The former backup is lost");
            try (var files = Files.list(folder)) {
                h.assertTrue(files.filter(file -> file.toString().endsWith(".tmp")).count() == left.length, "The check left a file of its own");
            }
        } finally { forget(loader, folder); }
        h.succeed();
    }

    /** A program that opens the file in the middle of the check, as an antivirus may: the settings stay where the loader and the player look. */
    @GameTest(template = "empty")
    public static void aFileGrabbedInTheMiddleOfTheCheckKeepsTheSettings(GameTestHelper h) throws Exception {
        // A race, hence the tries: the program wins most of them on Windows and none on Linux, where an open file does not stop a rename.
        for (int attempt = 0; attempt < 50; attempt++) {
            Path folder = Files.createTempDirectory("aicompanion-settings-"), aside = folder.resolve("aicompanion-client.toml.tmp");
            var loader = new ConfigTracker();
            settings(loader, folder, folder.resolve("aicompanion-client.toml").toString(), "sk-or-v1-secret");
            var done = new java.util.concurrent.atomic.AtomicBoolean();
            var program = new Thread(() -> {
                while (!done.get()) try (var open = new java.io.RandomAccessFile(aside.toFile(), "r")) {
                    while (!done.get()) Thread.onSpinWait();
                } catch (java.io.IOException notThereYet) { }
            });
            program.start();
            try {
                String crash = load(loader, folder);
                h.assertTrue(kept(folder), "The settings are gone at try " + attempt + ": " + crash);
                h.assertFalse(crash.contains("secret"), "The key is in the crash report");
            } finally {
                done.set(true);
                program.join();
                forget(loader, folder);
            }
        }
        h.succeed();
    }

    /** Settings taken from «defaultconfigs» and written by another build: NeoForge wrote all of them into the log, then each corrected entry. */
    @GameTest(template = "empty")
    public static void settingsFromTheDefaultFolderAreNotWrittenIntoTheLog(GameTestHelper h) throws Exception {
        var lines = new java.util.concurrent.ConcurrentLinkedQueue<String>();
        var log = ((LoggerContext) LogManager.getContext(net.neoforged.neoforge.common.ModConfigSpec.class.getClassLoader(), false)).getRootLogger();
        var ear = new AbstractAppender("aicompanion-default-test", null, null, true, Property.EMPTY_ARRAY) {
            @Override public void append(LogEvent event) { lines.add(event.getMessage().getFormattedMessage()); }
        };
        ear.start();
        log.addAppender(ear);
        String name = "test-aicompanion-client.toml", another = "test-another-client.toml";
        Path folder = Files.createTempDirectory("aicompanion-settings-");
        Path shared = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve(net.neoforged.fml.loading.FMLConfig.defaultConfigPath());
        Path defaults = shared.resolve(name), others = shared.resolve(another);
        var loader = new ConfigTracker();
        try {
            var settings = settings(loader, folder, name, "''");
            settings(loader, folder, another, "''");
            Files.delete(folder.resolve(name));
            Files.delete(folder.resolve(another));
            Files.createDirectories(shared);
            // A name in another case is an entry of its own to the loader: it is removed, with its value in the line about it.
            Files.writeString(defaults, "apiKey = 'sk-or-v1-secret'\napikey = 'sk-or-v1-secret'\nfromAnotherBuild = true\n");
            Files.writeString(others, "apiKey = 'another-value'\nunknownThere = 'another-entry'\n");
            loader.loadConfigs(ModConfig.Type.CLIENT, folder);
            h.assertTrue(settings.get().equals("sk-or-v1-secret"), "The default settings were not taken");
            String leak = lines.stream().filter(line -> line.contains("secret")).findFirst().orElse("");
            h.assertTrue(leak.isEmpty(), "The key is in the log: " + leak);
            h.assertTrue(lines.stream().anyMatch(line -> line.contains(another) && line.contains("another-value")), "The line about the settings of another mod is gone");
            h.assertTrue(lines.stream().anyMatch(line -> line.contains("unknownThere") && line.contains("another-entry")), "The line about an entry of another mod is gone");
        } finally {
            log.removeAppender(ear);
            Files.deleteIfExists(defaults);
            Files.deleteIfExists(others);
            forget(loader, folder);
        }
        h.succeed();
    }

    private static net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<String> settings(ConfigTracker loader, Path folder, String name, String typed) throws Exception {
        Files.writeString(folder.resolve(name), "apiKey" + " = " + typed + "\n");
        var spec = new net.neoforged.neoforge.common.ModConfigSpec.Builder();
        var value = spec.define("apiKey", "");
        loader.registerConfig(ModConfig.Type.CLIENT, spec.build(), net.neoforged.fml.ModList.get().getModContainerById(AICompanionMod.MOD_ID).orElseThrow(), name);
        return value;
    }

    /** The stack trace of what stopped the loader, or nothing. */
    private static String load(ConfigTracker loader, Path folder) {
        var crash = new java.io.StringWriter();
        try { loader.loadConfigs(ModConfig.Type.CLIENT, folder); }
        catch (RuntimeException stopped) { stopped.printStackTrace(new java.io.PrintWriter(crash)); }
        return crash.toString();
    }

    /** The key is still in the settings file or in the latest backup. */
    private static boolean kept(Path folder) throws java.io.IOException {
        for (String name : new String[]{"aicompanion-client.toml", "aicompanion-client-1.toml.bak"}) {
            Path file = folder.resolve(name);
            if (Files.exists(file) && Files.readString(file).contains("sk-or-v1-secret")) return true;
        }
        return false;
    }

    private static void forget(ConfigTracker loader, Path folder) throws java.io.IOException {
        loader.unloadConfigs(ModConfig.Type.CLIENT);
        try (var files = Files.list(folder)) { files.forEach(left -> { left.toFile().setWritable(true); left.toFile().delete(); }); }
        folder.toFile().delete();
    }
}
