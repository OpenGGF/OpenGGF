package com.openggf.serialization;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;

/** Creates engine mappers with the binding supplied by the current runtime package. */
public final class EngineMappers {
    private EngineMappers() {}

    public static ObjectMapper json() {
        return new ObjectMapper();
    }

    public static ObjectMapper json(JsonFactory factory) {
        return new ObjectMapper(factory);
    }

    public static JsonMapper.Builder jsonBuilder(JsonFactory factory) {
        return JsonMapper.builder(factory);
    }

    public static YAMLMapper yaml() {
        return new YAMLMapper();
    }
}
