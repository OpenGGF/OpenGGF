package com.openggf.android.artprobe;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.os.Debug;
import android.os.Trace;

import com.openggf.tools.ArtFeasibilityProbe;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;

public final class ProbeInstrumentation extends Instrumentation {
    private Bundle arguments;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        this.arguments = arguments;
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Path files = getTargetContext().getFilesDir().toPath();
            System.setProperty("user.home", files.toString());
            String game = arguments.getString("game", "s1");
            result.putString("stream", "\n" + ArtFeasibilityProbe.run(
                    files.resolve(game + ".gen"), files, game,
                    arguments.getString("fm", "off"),
                    Boolean.parseBoolean(arguments.getString("rewind", "false")),
                    Integer.parseInt(arguments.getString("frames",
                            Integer.toString(ArtFeasibilityProbe.BENCHMARK_FRAMES))),
                    Debug::getRuntimeStat, active -> {
                        if (active) Trace.beginSection("OpenGGF probe frames");
                        else Trace.endSection();
                    }));
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            StringWriter trace = new StringWriter();
            failure.printStackTrace(new PrintWriter(trace));
            result.putString("stream", "\n" + trace);
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
