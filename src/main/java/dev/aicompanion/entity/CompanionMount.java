package dev.aicompanion.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.horse.AbstractHorse;

/** What he can have to ride (or, a llama, to lead). Zombie and skeleton horses and a trader's llama are not among them. */
public enum CompanionMount {
    HORSE("", EntityType.HORSE, "лошадь", "лошадь", "своя лошадь", "своей лошади"),
    DONKEY("donkey", EntityType.DONKEY, "осёл", "осла", "свой осёл", "своего осла"),
    MULE("mule", EntityType.MULE, "мул", "мула", "свой мул", "своего мула"),
    LLAMA("llama", EntityType.LLAMA, "лама", "ламу", "своя лама", "своей ламы"),
    CAMEL("camel", EntityType.CAMEL, "верблюд", "верблюда", "свой верблюд", "своего верблюда");

    /** The item of a plan step; a horse is the empty one, as it always was. */
    public final String item;
    final String name, accusative, none;
    private final String own;
    private final EntityType<?> type;

    CompanionMount(String item, EntityType<?> type, String name, String accusative, String own, String none) {
        this.item = item;
        this.type = type;
        this.name = name;
        this.accusative = accusative;
        this.own = own;
        this.none = none;
    }

    String own() { return own; }

    public static CompanionMount byItem(String item) {
        for (var mount : values()) if (mount.item.equals(item)) return mount;
        return null;
    }

    /** «лошадь», «верблюда»: for «я хочу сесть на …». */
    public static String spoken(String item) {
        var mount = byItem(item);
        return (mount == null ? HORSE : mount).accusative;
    }

    static CompanionMount of(AbstractHorse animal) {
        for (var mount : values()) if (mount.type == animal.getType()) return mount;
        return null;
    }
}
