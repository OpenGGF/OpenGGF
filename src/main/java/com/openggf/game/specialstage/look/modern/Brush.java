package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookKit;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** One of a {@link ModernScene}'s programs. What the whole scene knows, it is told once a picture, and only what its shaders ask for. */
public final class Brush implements LookKit.Resource {
    public final LookKit.Program program;
    private final List<Map.Entry<String, ModernScene.Fact>> asks;
    private boolean told;

    Brush(String vertex, String fragment, Map<String, ModernScene.Fact> facts, String... defined) throws IOException {
        program = new LookKit.Program(vertex, fragment, defined);
        asks = facts.entrySet().stream().filter(fact -> program.has(fact.getKey())).map(fact -> Map.entry(fact.getKey(), fact.getValue())).toList();
    }

    LookKit.Program use() {
        program.use();
        if (told) return program;
        for (var fact : asks) fact.getValue().tell(program, fact.getKey());
        told = true;
        return program;
    }

    void forget() {
        told = false;
    }

    @Override public void close() {
        program.close();
    }
}
