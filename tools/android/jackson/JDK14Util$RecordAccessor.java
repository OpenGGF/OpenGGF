package com.fasterxml.jackson.databind.jdk14;

import com.openggf.platform.Records;

// Android replacement for Jackson's runtime metadata reader. The rest of
// JDK14Util continues to choose and bind creators using Jackson's own rules.
final class JDK14Util$RecordAccessor {
    private static final JDK14Util$RecordAccessor INSTANCE = new JDK14Util$RecordAccessor();

    public static JDK14Util$RecordAccessor instance() {
        return INSTANCE;
    }

    public String[] getRecordFieldNames(Class<?> type) {
        if (!Records.isRecord(type)) {
            return null;
        }
        return Records.components(type).stream().map(Records.Component::name).toArray(String[]::new);
    }

    public JDK14Util.RawTypeName[] getRecordFields(Class<?> type) {
        if (!Records.isRecord(type)) {
            return null;
        }
        return Records.components(type).stream()
                .map(component -> new JDK14Util.RawTypeName(component.type(), component.name()))
                .toArray(JDK14Util.RawTypeName[]::new);
    }
}
