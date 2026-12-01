// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.json.JSONException;

/**
 * Source entry for importing and selecting profiles, and for re-resolving package policy. It does
 * not start the kernel executor or claim that transparent proxy is enabled on a device.
 */
final class ProxyService {
  private final Context context;
  private final ProxyStore store;

  ProxyService(Context context) {
    this.context = context.getApplicationContext();
    store = new ProxyStore(this.context);
  }

  ProxyStore store() {
    return store;
  }

  boolean importToolPresent() {
    return new File(ProxyStore.IMPORT_TOOL).isFile();
  }

  boolean policyToolPresent() {
    return new File(ProxyStore.POLICY_TOOL).isFile();
  }

  byte[] runImportTool(byte[] raw, boolean subscription) throws IOException {
    if (!importToolPresent()) throw new IOException("Import tool missing");
    return execute(
        raw,
        ProxyStore.IMPORT_TOOL,
        subscription ? new String[] {ProxyStore.IMPORT_TOOL, "--subscription"}
            : new String[] {ProxyStore.IMPORT_TOOL});
  }

  byte[] runPolicyNormalize(byte[] uidPolicy) throws IOException {
    if (!policyToolPresent()) throw new IOException("Policy tool missing");
    return execute(uidPolicy, ProxyStore.POLICY_TOOL, new String[] {ProxyStore.POLICY_TOOL});
  }

  ProxyPolicy.Resolved resolve() throws IOException {
    return store.policy().resolve(context, Set.of());
  }

  /**
   * Prepares a UID policy and, when the packaged tool exists, normalizes it. Kernel session start
   * remains the system controller's job and is not invoked here.
   */
  byte[] prepareUidPolicy() throws IOException, JSONException {
    final byte[] resolved = resolve().uidPolicy();
    if (!policyToolPresent()) return resolved;
    return runPolicyNormalize(resolved);
  }

  void reresolve() throws IOException {
    resolve();
  }

  private static byte[] execute(byte[] input, String binary, String[] command) throws IOException {
    final File exe = new File(binary);
    if (!exe.isFile() || !exe.canExecute()) throw new IOException("Proxy helper is not installed");
    final Process process = new ProcessBuilder(command)
        .redirectError(new File("/dev/null"))
        .start();
    final FutureTask<byte[]> exchange = new FutureTask<>(() -> {
      try (var output = process.getOutputStream()) {
        output.write(input);
      }
      final ByteArrayOutputStream stdout = new ByteArrayOutputStream();
      try (InputStream in = process.getInputStream()) {
        final byte[] buffer = new byte[4096];
        int size;
        while ((size = in.read(buffer)) != -1) {
          if (stdout.size() + size > 4 * 1024 * 1024) {
            throw new IOException("Helper output too large");
          }
          stdout.write(buffer, 0, size);
        }
      }
      if (process.waitFor() != 0) throw new IOException("Proxy helper rejected the input");
      return stdout.toByteArray();
    });
    final Thread worker = new Thread(exchange, "Aurora proxy helper I/O");
    try {
      worker.start();
      return exchange.get(30, TimeUnit.SECONDS);
    } catch (TimeoutException timeout) {
      throw new IOException("Proxy helper timed out", timeout);
    } catch (ExecutionException failure) {
      throw new IOException("Proxy helper failed", failure.getCause());
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IOException("Proxy helper interrupted", interrupted);
    } finally {
      process.destroyForcibly();
      exchange.cancel(true);
    }
  }
}
