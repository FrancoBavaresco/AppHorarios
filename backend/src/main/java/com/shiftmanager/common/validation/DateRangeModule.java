package com.shiftmanager.common.validation;

import org.springframework.stereotype.Component;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.ext.javatime.deser.LocalDateDeserializer;
import tools.jackson.databind.module.SimpleModule;

import java.time.LocalDate;

/** Años con más de cuatro cifras o anteriores a 1900 responden 400; lo demás lo valida cada campo, que así puede marcar cuál es. */
@Component
public class DateRangeModule extends SimpleModule {
    public DateRangeModule() {
        super("date-range");
        addDeserializer(LocalDate.class, new StdDeserializer<LocalDate>(LocalDate.class) {
            @Override
            public LocalDate deserialize(JsonParser p, DeserializationContext ctx) {
                LocalDate d = LocalDateDeserializer.INSTANCE.deserialize(p, ctx);
                if (d != null && (d.getYear() < 1900 || d.getYear() > 9999)) {
                    return (LocalDate) ctx.handleWeirdStringValue(LocalDate.class, d.toString(), "año fuera de rango");
                }
                return d;
            }
        });
    }
}
