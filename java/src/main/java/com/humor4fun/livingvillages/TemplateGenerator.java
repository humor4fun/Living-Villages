package com.humor4fun.livingvillages;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.graalvm.polyglot.*;
import org.graalvm.polyglot.io.IOAccess;

/** Pure JSON boundary around trusted bundled code. No Minecraft objects enter this class. */
final class TemplateGenerator implements AutoCloseable {
  static final int MAX_INPUT = 128 * 1024, MAX_OUTPUT = 8 * 1024 * 1024;
  private volatile Context context;
  private final AtomicBoolean cancelled = new AtomicBoolean();

  static Context newContext() {
    return Context.newBuilder("js")
        .allowAllAccess(false)
        .allowHostAccess(HostAccess.NONE)
        .allowHostClassLookup(null)
        .allowHostClassLoading(false)
        .allowIO(IOAccess.NONE)
        .allowNativeAccess(false)
        .allowCreateThread(false)
        .allowCreateProcess(false)
        .allowEnvironmentAccess(EnvironmentAccess.NONE)
        .allowPolyglotAccess(PolyglotAccess.NONE)
        // GraalJS 24.2.2's polymorphic property cache corrupts coordinates in
        // array literals after room shapes change. Generic reads preserve exact
        // shared Node output; the castle UINT_MAX fixture exercises this path.
        .allowExperimentalOptions(true)
        .option("js.property-cache-limit", "0")
        .option("engine.WarnInterpreterOnly", "false")
        .option("js.ecmascript-version", "2024")
        .option("js.load", "false")
        .option("js.print", "false")
        .option("js.console", "false")
        .build();
  }

  String generate(String input) throws IOException {
    if (input.length() > MAX_INPUT)
      throw new IllegalArgumentException("Blueprint input exceeds safe limit");
    if (cancelled.get()) throw new CancellationException("Blueprint request cancelled");
    try (Context c = newContext()) {
      context = c;
      if (cancelled.get()) throw new CancellationException("Blueprint request cancelled");
      String source;
      try (var stream =
          TemplateGenerator.class.getResourceAsStream(
              "/data/living_villages/catalog/generator.js")) {
        if (stream == null) throw new IOException("Bundled blueprint generator is missing");
        source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
      }
      var api =
          c.eval(Source.newBuilder("js", source, "living-villages-generator.js").buildLiteral());
      String result = api.getMember("nativeTemplate").execute(input).asString();
      if (result.length() > MAX_OUTPUT)
        throw new IllegalStateException("Blueprint output exceeds safe limit; saved seed retained");
      return result;
    } finally {
      context = null;
    }
  }

  @Override
  public void close() {
    cancelled.set(true);
    Context c = context;
    if (c != null) c.close(true); // Interrupt guest execution, not only its Java Future.
  }
}
