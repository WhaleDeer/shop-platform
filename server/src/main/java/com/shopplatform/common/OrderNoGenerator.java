package com.shopplatform.common;

import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

@Component
public class OrderNoGenerator {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");

    public String generate(String prefix) {
        String ts = FMT.format(OffsetDateTime.now(ZONE));
        int rand = ThreadLocalRandom.current().nextInt(10000);
        return prefix + ts + String.format("%04d", rand);
    }
}
