package dev.aicompanion;

import com.electronwill.nightconfig.core.io.ParsingException;
import com.mojang.logging.LogUtils;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.LoggingException;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.filter.AbstractFilter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Keeps a key out of latest.log. NeoForge's config loader writes the value it could not read into its warning, and in the settings
 * of this mod that is usually a key typed without quotes. Settings taken from «defaultconfigs» and written by another build it writes
 * whole. Only those lines are replaced, only for this file. The file itself is left to the loader: it reads it at the start and after
 * every edit made while the game runs, each time before any code of the mod.
 */
final class CompanionConfigLog extends AbstractFilter {
    private static final String NAME = AICompanionMod.MOD_ID + "-client";

    /** Whether the last line with a whole file was about this mod's settings. */
    private final ThreadLocal<Boolean> ours = ThreadLocal.withInitial(() -> false);

    private CompanionConfigLog() { }

    /** Before the settings are registered. Log4j keeps its loggers by class loader; the loader's own one was made by LogUtils. */
    static void guard() {
        guard(LogUtils.class.getClassLoader(), ConfigTracker.class);
        guard(ModConfigSpec.class.getClassLoader(), ModConfigSpec.class);
    }

    private static void guard(ClassLoader owner, Class<?> writer) {
        if (!(LogManager.getContext(owner, false) instanceof LoggerContext context)) return;
        var loader = context.getLogger(writer.getName());
        loader.addFilter(new CompanionConfigLog());
        // The filter gives the loader settings of its own, copied from the root logger; without this line they reach no file, and all its lines are lost.
        loader.setAdditive(true);
    }

    @Override
    public Result filter(LogEvent event) {
        Object[] about = event.getMessage().getParameters();
        if (about == null) return Result.NEUTRAL;
        boolean unreadable = Arrays.stream(about).anyMatch(ParsingException.class::isInstance);
        boolean whole = Arrays.stream(about).anyMatch(IConfigSpec.ILoadedConfig.class::isInstance);
        // The lines about single entries name no file and quote the former value. They follow the line with the whole file, on its thread.
        if (!unreadable && !whole) return about.length == 4 && ours.get() ? Result.DENY : Result.NEUTRAL;
        boolean named = event.getMessage().getFormattedMessage().contains(NAME + ".toml");
        if (whole) ours.set(named);
        if (!named) return Result.NEUTRAL;
        if (!unreadable) {
            // One value in ModConfigSpec's line about another build; the loader's own lines with the file give its name too.
            AICompanionMod.LOGGER.warn(about.length == 1 ? "The settings {}.toml were written by another build and are corrected. They are not written here: the keys are among them."
                    : "A line with all the settings of {}.toml is not written here: the keys are among them.", NAME);
            return Result.DENY;
        }
        Path file = FMLPaths.CONFIGDIR.get().resolve(String.valueOf(about[0]));
        // The loader moves the former backups along, copies the file and deletes it. A backup it cannot move or delete leaves no copy at all.
        for (int i = 1; i <= 5; i++) makeReplaceable(file, file.resolveSibling(NAME + "-" + i + ".toml.bak"));
        makeReplaceable(file, file);
        AICompanionMod.LOGGER.warn("The settings {}.toml could not be read and go back to the defaults; the former file is kept beside it as {}-1.toml.bak. "
                + "Most often a key or an address stands there without quotes. What exactly is wrong is not written here: it may be the key.", NAME, NAME);
        return Result.DENY;
    }

    /**
     * The loader deletes the file next. When it cannot, it throws the parser's error with the value inside, and that goes to the error
     * screen, the crash report and the log. So the file and its backups are tried here first, and the error that stops the loader is one
     * without the value.
     */
    private static void makeReplaceable(Path settings, Path file) {
        if (!Files.exists(file)) return;
        file.toFile().setWritable(true); // Windows does not delete a read-only file, and a backup keeps the mark of the file it was copied from
        // A former check that failed may have left the only copy of the settings under such a name: it is never written over.
        Path aside = file.resolveSibling(file.getFileName() + ".tmp");
        for (int i = 2; Files.exists(aside); i++) aside = file.resolveSibling(file.getFileName() + "-" + i + ".tmp");
        try {
            Files.move(file, aside);
            try {
                Files.move(aside, file);
            } catch (IOException grabbed) {
                Files.copy(aside, file); // opened by another program in between: the content does not stay under the other name only
                try {
                    Files.delete(aside);
                } catch (IOException stillOpen) {
                    AICompanionMod.LOGGER.warn("A copy of the settings with the keys is left in {}: another program holds it open. It can be deleted.", aside.getFileName());
                }
            }
        } catch (IOException held) {
            // The only exception log4j lets through to the one who writes the line.
            throw new LoggingException("The settings " + settings.getFileName() + " could not be read, and " + file.getFileName() + " cannot be replaced: it is open "
                    + "in another program or closed for writing. Close that program. Most often a key or an address stands in the settings without quotes: put them in, "
                    + "or delete the settings file." + (Files.exists(file) ? "" : " Its content is now in " + aside.getFileName() + "."), held);
        }
    }
}
