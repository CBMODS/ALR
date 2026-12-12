package androidx.annotation;
import java.lang.annotation.*;
@Documented @Retention(RetentionPolicy.CLASS) @Target({ElementType.METHOD,ElementType.CONSTRUCTOR,ElementType.TYPE,ElementType.FIELD})
public @interface RequiresApi { int value() default 1; int api() default 1; }
