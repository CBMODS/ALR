package org.apache.commons.lang3.reflect;

import java.lang.reflect.Field;

/**
 * Minimal compatibility shim for the single commons-lang3 member referenced by
 * commons-compress' optional Pack200 adapter
 * (Pack200UnpackerAdapter references FieldUtils.readField).
 *
 * ALR never unpacks Pack200 archives, so this only needs to resolve; it still
 * implements the documented behaviour of searching the class hierarchy and
 * honouring {@code forceAccess}.
 */
public final class FieldUtils {

    private FieldUtils() {
    }

    public static Object readField(final Object target, final String fieldName,
                                   final boolean forceAccess) throws IllegalAccessException {
        if (target == null) {
            throw new IllegalArgumentException("target is null");
        }
        if (fieldName == null) {
            throw new IllegalArgumentException("fieldName is null");
        }
        IllegalAccessException last = null;
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            try {
                final Field f = c.getDeclaredField(fieldName);
                if (!f.isAccessible()) {
                    if (!forceAccess) {
                        throw new IllegalAccessException("Cannot access field " + fieldName
                                + " without forceAccess");
                    }
                    f.setAccessible(true);
                }
                return f.get(target);
            } catch (NoSuchFieldException e) {
                // keep walking
            } catch (IllegalAccessException e) {
                last = e;
            }
        }
        if (last != null) {
            throw last;
        }
        throw new IllegalAccessException("Cannot locate field " + fieldName
                + " on " + target.getClass().getName());
    }

    public static Object readField(final Object target, final String fieldName)
            throws IllegalAccessException {
        return readField(target, fieldName, false);
    }
}
