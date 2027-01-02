package com.openggf.game.soniccd.level;

import com.openggf.game.soniccd.CdReleaseVariant;

import java.util.function.Function;

/**
 * Two link layouts for the 70 stage programs and three demos. The regional
 * catalogue generator checks that each Japanese program is byte-identical to
 * its European counterpart. Each image selects its own tables so a donor read
 * or a second session cannot change a running game's offsets.
 */
public record CdStageTables<T>(T usa, T japanEurope) {
    public static <T> CdStageTables<T> load(String resource, Function<String, T> read) {
        return new CdStageTables<>(read.apply(resource), read.apply(resource.replace("/soniccd/", "/soniccd/jp-eu/")));
    }

    public T forRelease(CdReleaseVariant variant) {
        return switch (variant) {
            case USA -> usa;
            case JAPAN, EUROPE -> japanEurope;
        };
    }

    public <U> CdStageTables<U> map(Function<T, U> read) {
        return new CdStageTables<>(read.apply(usa), read.apply(japanEurope));
    }
}
