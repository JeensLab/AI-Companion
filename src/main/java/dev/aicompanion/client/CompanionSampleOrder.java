package dev.aicompanion.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;
import java.util.regex.Pattern;

public final class CompanionSampleOrder {
    public static final String ACTION = "bring_sample";
    public static final int MAX_COUNT = 99;
    private static final String SAME = "(?:таких(?:\\s*же)?|(?:так(?:ое|ие|ой|ую|ого)|то(?:го)?|столько)\\s*же)";
    private static final Pattern REQUEST = Pattern.compile(
            "(?:(?:олег|олежа|бро|братан|йоу|эй|пожалуйста|можешь|давай) )*"
                    + "(?:принеси(?:те)?|принести|притащи|достань|добудь|набери|найди)"
                    + " (?:мне )?(?:пожалуйста )?(?:еще )?" + SAME + "(?: (?:и )?(?:еще )?" + SAME + ")?"
                    + "(?: (?:как у меня|как в руке|по образцу|мне|пожалуйста|бро))*");

    public static boolean matches(String text) {
        return REQUEST.matcher(text.toLowerCase(Locale.ROOT).replace('ё', 'е')
                .replaceAll("[,!?\\.]+", " ").replaceAll("\\s+", " ").strip()).matches();
    }

    public enum CraftAnswer { YES, NO, OTHER }

    public static CraftAnswer craftAnswer(String text, String name) {
        // A question or compound instruction does not answer the prompt.
        if (text.indexOf('?') >= 0) return CraftAnswer.OTHER;
        String words = text.toLowerCase(Locale.ROOT).replace('ё', 'е')
                .replaceAll("[,.!]+", " ").strip().replaceAll("\\s+", " ");
        String address = name.toLowerCase(Locale.ROOT).replace('ё', 'е') + " ";
        if (words.startsWith(address)) words = words.substring(address.length());
        if (words.matches("(?:нет|не надо|не крафти|не скрафти|давай без крафта)(?: спасибо)?")) return CraftAnswer.NO;
        if (words.matches("(?:да|давай|ага|угу|окей|ок|хорошо|конечно)|(?:(?:да|давай|ага|угу|окей) )?(?:скрафти|крафти|скрафть|крафть|сделай)(?: (?:их|давай))?"))
            return CraftAnswer.YES;
        return CraftAnswer.OTHER;
    }

    public static PlannedAction action(ItemStack sample) {
        return new PlannedAction(ACTION, 0, sample.getCount(), BuiltInRegistries.ITEM.getKey(sample.getItem()).toString());
    }

    private CompanionSampleOrder() { }
}
