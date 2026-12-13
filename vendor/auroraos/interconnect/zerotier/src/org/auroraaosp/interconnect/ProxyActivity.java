// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;

public final class ProxyActivity extends InterconnectActivity {
  private static final int IMPORT_YAML = 1;
  private static final int IMPORT_SUBSCRIPTION = 2;
  private static final int IMPORT_V2RAY = 3;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private TextView status;
  private boolean busy;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    final Intent standalone = new Intent("org.auroraaosp.proxy.ACTION_OPEN");
    standalone.setPackage("org.auroraaosp.proxy");
    if (standalone.resolveActivity(getPackageManager()) != null) {
      startActivity(standalone);
      finish();
      return;
    }
    setTitle(R.string.proxy_title);
    final LinearLayout content = column();
    status = new TextView(this);
    statusText(status);
    content.addView(status);
    final LinearLayout imports = section(content, R.string.ui_import);
    button(imports, R.string.proxy_import_yaml, () -> pick(IMPORT_YAML, "application/*"));
    button(imports, R.string.proxy_import_subscription, () -> pick(IMPORT_SUBSCRIPTION, "text/*"));
    button(imports, R.string.proxy_import_v2ray, () -> pick(IMPORT_V2RAY, "application/json"));
    final LinearLayout settings = section(content, R.string.ui_policy);
    button(settings, R.string.proxy_switch, this::chooseActive);
    button(settings, R.string.proxy_mode, this::chooseMode);
    button(settings, R.string.proxy_apps, this::editApps);
    button(settings, R.string.proxy_plan_ready, this::preparePlan);
    showPage(content);
    refresh();
  }

  private void button(LinearLayout parent, int label, Runnable action) {
    final Button button = new Button(this);
    styleButton(button);
    button.setText(label);
    button.setOnClickListener(view -> action.run());
    parent.addView(button);
  }

  private void pick(int request, String type) {
    startActivityForResult(
        new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type),
        request);
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (result != RESULT_OK || data == null || data.getData() == null) return;
    final Uri uri = data.getData();
    run(
        () -> {
          final byte[] raw = read(uri);
          final ProxyStore store = new ProxyStore(this);
          if (request == IMPORT_V2RAY) {
            final V2RayPreview preview = V2RayPreview.inspect(raw);
            final ProxyStore.Profile profile = store.save(documentName(uri), "v2ray", raw);
            return () ->
                new AlertDialog.Builder(this)
                    .setTitle(R.string.proxy_preview_title)
                    .setMessage(
                        getString(R.string.proxy_supported_outbounds, preview.supportedOutbounds)
                            + "\n"
                            + getString(
                                R.string.proxy_unsupported,
                                String.join(", ", preview.unsupportedFields))
                            + (new ProxyService(this).importToolPresent()
                                ? ""
                                : "\n" + getString(R.string.proxy_no_tool)))
                    .setPositiveButton(android.R.string.ok, (d, w) -> activate(profile.id()))
                    .show();
          }
          final boolean subscription = request == IMPORT_SUBSCRIPTION;
          final ProxyService service = new ProxyService(this);
          if (service.importToolPresent()) {
            service.runImportTool(raw, subscription);
          }
          final ProxyStore.Profile profile =
              store.save(documentName(uri), subscription ? "subscription" : "yaml", raw);
          final boolean validated = service.importToolPresent();
          return () -> {
            status.setText(
                validated ? getString(R.string.proxy_imported) : getString(R.string.proxy_no_tool));
            activate(profile.id());
          };
        });
  }

  private void activate(String id) {
    run(
        () -> {
          new ProxyStore(this).setActive(id);
          return this::refresh;
        });
  }

  private void chooseActive() {
    run(
        () -> {
          final ProxyStore store = new ProxyStore(this);
          final List<ProxyStore.Profile> profiles = store.list();
          final String active = store.activeId();
          return () -> {
            if (profiles.isEmpty()) {
              status.setText(R.string.proxy_no_configs);
              return;
            }
            final String[] labels =
                profiles.stream()
                    .map(
                        profile ->
                            profile.name()
                                + (profile.id().equals(active) ? " *" : "")
                                + "\n"
                                + profile.kind())
                    .toArray(String[]::new);
            new AlertDialog.Builder(this)
                .setTitle(R.string.proxy_switch)
                .setItems(labels, (dialog, index) -> activate(profiles.get(index).id()))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
          };
        });
  }

  private void chooseMode() {
    new AlertDialog.Builder(this)
        .setTitle(R.string.proxy_mode)
        .setItems(
            new String[] {getString(R.string.proxy_mode_direct), getString(R.string.proxy_mode_proxy)},
            (dialog, index) ->
                run(
                    () -> {
                      final ProxyStore store = new ProxyStore(this);
                      store.savePolicy(
                          store.policy()
                              .withMode(index == 0 ? "default-direct" : "default-proxy"));
                      return this::refresh;
                    }))
        .setNegativeButton(android.R.string.cancel, null)
        .show();
  }

  private void editApps() {
    run(
        () -> {
          final ProxyStore store = new ProxyStore(this);
          final ProxyPolicy current = store.policy();
          return () -> {
            final var entries = new TreeMap<>(current.packages);
            final var installed = getPackageManager().getInstalledApplications(0);
            for (var app : installed) {
              if (!entries.containsKey(app.packageName) && app.enabled) {
                entries.putIfAbsent(app.packageName, "");
              }
            }
            final List<String> packages = new ArrayList<>(entries.keySet());
            final String[] labels = new String[packages.size()];
            for (int i = 0; i < packages.size(); i++) {
              final String pkg = packages.get(i);
              final String action = current.packages.getOrDefault(pkg, "");
              labels[i] = pkg + "\n" + actionLabel(action);
            }
            new AlertDialog.Builder(this)
                .setTitle(R.string.proxy_apps)
                .setItems(labels, (dialog, index) -> editApp(packages.get(index), current))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
          };
        });
  }

  private String actionLabel(String action) {
    return switch (action) {
      case "proxy" -> getString(R.string.proxy_action_proxy);
      case "direct" -> getString(R.string.proxy_action_direct);
      case "block" -> getString(R.string.proxy_action_block);
      default -> getString(R.string.proxy_mode);
    };
  }

  private void editApp(String pkg, ProxyPolicy current) {
    new AlertDialog.Builder(this)
        .setTitle(pkg)
        .setItems(
            new String[] {
              getString(R.string.proxy_action_proxy),
              getString(R.string.proxy_action_direct),
              getString(R.string.proxy_action_block),
              getString(R.string.proxy_mode)
            },
            (dialog, index) ->
                run(
                    () -> {
                      final Map<String, String> packages = new TreeMap<>(current.packages);
                      if (index == 3) packages.remove(pkg);
                      else packages.put(pkg, new String[] {"proxy", "direct", "block"}[index]);
                      new ProxyStore(this).savePolicy(ProxyPolicy.create(current.mode, packages));
                      return this::refresh;
                    }))
        .setNegativeButton(android.R.string.cancel, null)
        .show();
  }

  private void preparePlan() {
    run(
        () -> {
          new ProxyService(this).prepareUidPolicy();
          return () ->
              status.setText(
                  new ProxyService(this).policyToolPresent()
                      ? R.string.proxy_plan_ready
                      : R.string.proxy_missing_binary);
        });
  }

  private void refresh() {
    run(
        () -> {
          final ProxyStore store = new ProxyStore(this);
          final String active = store.activeId();
          String name = getString(R.string.proxy_no_configs);
          for (var profile : store.list()) {
            if (profile.id().equals(active)) name = profile.name();
          }
          final String label = name;
          final String mode =
              store.policy().mode.equals("default-proxy")
                  ? getString(R.string.proxy_mode_proxy)
                  : getString(R.string.proxy_mode_direct);
          return () -> status.setText(getString(R.string.proxy_active, label) + "\n" + mode);
        });
  }

  private interface Job {
    Runnable run() throws Exception;
  }

  private void run(Job job) {
    if (busy) return;
    busy = true;
    worker.execute(
        () -> {
          try {
            final Runnable next = job.run();
            runOnUiThread(
                () -> {
                  busy = false;
                  if (!isDestroyed() && !isFinishing() && next != null) next.run();
                });
          } catch (Exception error) {
            runOnUiThread(
                () -> {
                  busy = false;
                  if (!isDestroyed() && !isFinishing()) {
                    status.setText(R.string.proxy_store_failed);
                  }
                });
          }
        });
  }

  private byte[] read(Uri uri) throws IOException {
    try (InputStream input = getContentResolver().openInputStream(uri)) {
      if (input == null) throw new IOException("Cannot open document");
      final ByteArrayOutputStream output = new ByteArrayOutputStream();
      final byte[] buffer = new byte[4096];
      int size;
      long total = 0;
      while ((size = input.read(buffer)) > 0) {
        total += size;
        if (total > 4L * 1024 * 1024) throw new IOException("Document too large");
        output.write(buffer, 0, size);
      }
      return output.toByteArray();
    }
  }

  private String documentName(Uri uri) {
    String name = getString(R.string.cloud_unknown_document);
    try (var cursor =
        getContentResolver()
            .query(uri, new String[] {android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
      if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) name = cursor.getString(0);
    } catch (RuntimeException ignored) {
    }
    if (name.length() > 80) name = name.substring(0, 80);
    return name;
  }

  @Override
  protected void onDestroy() {
    worker.shutdownNow();
    super.onDestroy();
  }
}
