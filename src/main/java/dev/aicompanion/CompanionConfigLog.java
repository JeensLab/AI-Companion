package dev.aicompanion;

import com.electronwill.nightconfig.core.io.ParsingException;
import com.mojang.logging.LogUtils;
import net.neoforged.fml.config.ConfigTracker;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.filter.AbstractFilter;

/**
 * Keeps a key out of latest.log. NeoForge's config loader writes the value it could not read into its warning, and in the settings
 * of this mod that is usually a key typed without quotes. Only that line is replaced, only for this file. The file itself is left to
 * the loader: it reads it at the start and after every edit made while the game runs, each time before any code of the mod.
 */
final class CompanionConfigLog extends AbstractFilter {
    private static final String NAME = AICompanionMod.MOD_ID + "-client";

    private CompanionConfigLog() { }

    /** Before the settings are registered. Log4j keeps its loggers by class loader; the loader's own one was made by LogUtils. */
    static void guard() {
        if (!(LogManager.getContext(LogUtils.class.getClassLoader(), false) instanceof LoggerContext context)) return;
        var loader = context.getLogger(ConfigTracker.class.getName());
        loader.addFilter(new CompanionConfigLog());
        // The filter gives the loader settings of its own, copied from the root logger; without this line they reach no file, and all its lines are lost.
        loader.setAdditive(true);
    }

    @Override
    public Result filter(LogEvent event) {
        Object[] about = event.getMessage().getParameters();
        if (about == null || java.util.Arrays.stream(about).noneMatch(ParsingException.class::isInstance)
                || !event.getMessage().getFormattedMessage().contains(NAME + ".toml")) return Result.NEUTRAL;
        AICompanionMod.LOGGER.warn("The settings {}.toml could not be read and go back to the defaults; the former file is kept beside it as {}-1.toml.bak. "
                + "Most often a key or an address stands there without quotes. What exactly is wrong is not written here: it may be the key.", NAME, NAME);
        return Result.DENY;
    }
}
