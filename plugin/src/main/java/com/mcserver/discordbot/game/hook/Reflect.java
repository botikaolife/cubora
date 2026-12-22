package com.mcserver.discordbot.game.hook;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Calls into plugins that are not needed to build Minecord. Methods are looked up on public types, because the objects
 * behind them often belong to classes that are not public.
 */
public final class Reflect {

    private Reflect() { }

    public static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, true, loader);
    }

    public static Method method(Class<?> owner, String name, Class<?>... parameters) throws NoSuchMethodException {
        return owner.getMethod(name, parameters);
    }

    /** The first of these names that exists without parameters. */
    public static Method either(Class<?> owner, String... names) throws NoSuchMethodException {
        for (String name : names) {
            try {
                return owner.getMethod(name);
            } catch (NoSuchMethodException ignored) {
                // the next name
            }
        }
        throw new NoSuchMethodException(owner.getName() + "." + names[0]);
    }

    public static Object call(Method method, Object target, Object... arguments) {
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(method.getName() + " failed: " + e.getCause(), e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
