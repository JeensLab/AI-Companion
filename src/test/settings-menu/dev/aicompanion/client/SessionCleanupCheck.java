package dev.aicompanion.client;


import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Logout drops every static reference to the world: the ambient world, the mood panel and the remote state. */
public final class SessionCleanupCheck {
    private SessionCleanupCheck() {}

    public static void run() throws Exception {
        cleanupRunsEveryStepInOrder();
        ambientAndRemoteWorldsAreForgotten();
        moodPanelForgetsTheCompanionAndSampleTime();
    }
    private static void cleanupRunsEveryStepInOrder() {
        List<String> order = new ArrayList<>();
        new ClientSessionCleanup(List.of(() -> order.add("a"), () -> order.add("b"), () -> order.add("c"))).run();
        check(order.equals(List.of("a", "b", "c")), "Cleanup steps ran out of order: " + order);
        check(ClientSessionCleanup.defaults().size() == 8,
                "The logout no longer clears all eight states: " + ClientSessionCleanup.defaults().size());
    }

    private static void ambientAndRemoteWorldsAreForgotten() throws Exception {
        Class<?> ambient = Class.forName("dev.aicompanion.client.CompanionAmbientClient");
        set(ambient, "world", new Object());
        set(ambient, "lineWorld", new Object());
        set(ambient, "lineCompanion", java.util.UUID.randomUUID());
        invoke(ambient, "forgetWorld");
        check(get(ambient, "world") == null && get(ambient, "lineWorld") == null,
                "The ambient client still holds the world");
        Class<?> context = Class.forName("dev.aicompanion.client.GameContext");
        set(context, "remoteWorld", new Object());
        invoke(context, "forgetWorld");
        check(get(context, "remoteWorld") == null, "GameContext still holds the remote world");
    }

    private static void moodPanelForgetsTheCompanionAndSampleTime() throws Exception {
        Object companion = bare(Class.forName("dev.aicompanion.entity.CompanionEntity"));
        Class<?> panel = Class.forName("dev.aicompanion.client.CompanionMoodPanel");
        set(panel, "companion", companion);
        set(panel, "sampledAt", 42L);
        invoke(panel, "forgetWorld");
        check(get(panel, "companion") == null, "The mood panel still holds the companion");
        check(Long.valueOf(Long.MIN_VALUE).equals(get(panel, "sampledAt")), "The mood panel kept its sample time");
    }

    private static void check(boolean right, String wrong) { if (!right) throw new AssertionError("Session cleanup: " + wrong); }

    private static Object bare(Class<?> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field instance = unsafe.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        return unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type);
    }

    private static Object get(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static void set(Class<?> type, String name, Object value) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }

    private static void invoke(Class<?> type, String name) throws Exception {
        Method method = type.getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(null);
    }
}
