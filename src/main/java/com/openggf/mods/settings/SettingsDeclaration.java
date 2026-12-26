package com.openggf.mods.settings;

/** One validated settings format per owner. Both formats can write settings.txt. */
public sealed interface SettingsDeclaration permits ModSettingsSchema, GroupedSettingsSchema { }
