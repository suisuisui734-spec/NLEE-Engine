package com.winlator.nlee;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import java.io.File;
import java.io.FileOutputStream;
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

/** UI for importing and selecting optional NLEE package-store runtimes. */
public final class NleeRuntimePackageDialog extends DialogFragment {
    private static final int OPEN_PACKAGE_REQUEST = 9201;
    private Spinner componentSpinner;
    private Spinner abiSpinner;
    private Spinner versionsSpinner;
    private EditText versionInput;
    private EditText shaInput;
    private EditText dependenciesInput;
    private TextView statusView;

    @NonNull
    @Override
    public AlertDialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Context context = requireContext();
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(24, 12, 24, 8);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(content);

        addLabel(content, "Runtime component");
        componentSpinner = addSpinner(content, new String[]{"box64", "wine", "glibc", "dxvk", "vkd3d", "graphics-driver"});
        addLabel(content, "Version");
        versionInput = addInput(content, "Example: 0.4.4");
        addLabel(content, "Package ABI");
        abiSpinner = addSpinner(content, new String[]{"arm64-v8a", "any"});
        addLabel(content, "Expected SHA-256 (from trusted release metadata)");
        shaInput = addInput(content, "64 hexadecimal characters");
        addLabel(content, "Dependencies (comma-separated component IDs; optional)");
        dependenciesInput = addInput(content, "Example: box64,glibc");

        Button importButton = new Button(context);
        importButton.setText("Select .tar.zst and install");
        content.addView(importButton);
        importButton.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{"application/zstd", "application/x-zstd", "application/octet-stream"});
            startActivityForResult(intent, OPEN_PACKAGE_REQUEST);
        });

        addLabel(content, "Installed package-store versions");
        versionsSpinner = addSpinner(content, new String[]{"Loading..."});
        Button activateButton = new Button(context);
        activateButton.setText("Activate selected version");
        content.addView(activateButton);
        activateButton.setOnClickListener(v -> activateSelectedVersion());

        Button preflightButton = new Button(context);
        preflightButton.setText("Check Box64 execution prerequisites");
        content.addView(preflightButton);
        preflightButton.setOnClickListener(v -> inspectBox64Execution());

        Button dependencyButton = new Button(context);
        dependencyButton.setText("Resolve Box64 runtime dependencies");
        content.addView(dependencyButton);
        dependencyButton.setOnClickListener(v -> inspectBox64Dependencies());

        statusView = new TextView(context);
        statusView.setText("SHA-256 verifies file integrity, not publisher identity. Use checksums from a trusted official release. Installed packages remain in private NLEE storage and are not yet connected to Winlator containers.");
        statusView.setTextIsSelectable(true);
        statusView.setPadding(0, 12, 0, 8);
        content.addView(statusView);

        componentSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) { refreshVersions(); }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        refreshVersions();
        return new AlertDialog.Builder(context)
                .setTitle("NLEE Runtime Package Manager")
                .setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
    }

    private void addLabel(LinearLayout parent, String value) {
        TextView label = new TextView(requireContext());
        label.setText(value);
        label.setPadding(0, 8, 0, 2);
        parent.addView(label);
    }

    private Spinner addSpinner(LinearLayout parent, String[] values) {
        Spinner spinner = new Spinner(requireContext());
        spinner.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item, values));
        parent.addView(spinner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return spinner;
    }

    private EditText addInput(LinearLayout parent, String hint) {
        EditText input = new EditText(requireContext());
        input.setSingleLine(true);
        input.setHint(hint);
        parent.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return input;
    }

    private void refreshVersions() {
        if (versionsSpinner == null || componentSpinner == null) return;
        List<String> versions = NleeRuntimeInstaller.getInstalledVersions(requireContext(),
                componentSpinner.getSelectedItem().toString());
        ArrayList<String> labels = new ArrayList<>(versions);
        if (labels.isEmpty()) labels.add("(none installed)");
        versionsSpinner.setAdapter(new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, labels));
        String active = NleeRuntimeInstaller.getActiveVersion(requireContext(),
                componentSpinner.getSelectedItem().toString());
        if (statusView != null) statusView.setText("Active package-store version: " +
                (active.isEmpty() ? "none" : active) +
                "\nSHA-256 verifies integrity only; it does not authenticate the publisher. " +
                "These packages are not yet connected to Winlator containers.");
    }

    private void inspectBox64Execution() {
        if (!"box64".equals(componentSpinner.getSelectedItem().toString())) {
            statusView.setText("Select the box64 component first.");
            return;
        }
        Object selected = versionsSpinner.getSelectedItem();
        if (selected == null || "(none installed)".contentEquals(selected.toString())) {
            statusView.setText("No installed Box64 package is selected.");
            return;
        }
        String version = selected.toString();
        File versionRoot = new File(new File(new File(requireContext().getFilesDir(),
                "nlee-runtimes"), "box64"), version);
        NleeBox64RuntimeLayout.Result layout = NleeBox64RuntimeLayout.inspect(versionRoot);
        if (!layout.valid) {
            statusView.setText("BLOCKED: Box64 package layout is invalid. " + layout.reason);
            return;
        }
        StringBuilder mountInfo = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/self/mountinfo"))) {
            String line;
            while ((line = reader.readLine()) != null) mountInfo.append(line).append('\n');
        } catch (Exception error) {
            statusView.setText("UNKNOWN: Android mount information is unavailable.");
            return;
        }
        NleeRuntimeExecutionPreflight.Result result =
                NleeRuntimeExecutionPreflight.inspect(requireContext().getFilesDir(),
                        versionRoot, layout.executable, mountInfo.toString());
        String neededLibraries = "unavailable";
        try {
            NleeElfDynamicInfo elfInfo = NleeElfDynamicInfo.inspect(layout.executable);
            if (elfInfo.neededLibraries.isEmpty()) {
                neededLibraries = "(none declared)";
            } else {
                StringBuilder names = new StringBuilder();
                for (String name : elfInfo.neededLibraries) {
                    if (names.length() > 0) names.append(", ");
                    names.append(name);
                }
                neededLibraries = names.toString();
            }
        } catch (Exception ignored) {
            neededLibraries = "ELF dynamic metadata could not be read";
        }
        statusView.setText("Execution prerequisite: " + result.status +
                "\n" + result.reason +
                "\nMount: " + (result.mountPoint.isEmpty() ? "unknown" : result.mountPoint) +
                "\nELF interpreter: " + (result.interpreter.isEmpty() ? "unknown" : result.interpreter) +
                "\nDT_NEEDED: " + neededLibraries +
                "\nDependencies are listed, not resolved against Android linker namespaces." +
                "\nNo runtime was executed or connected to a container. SELinux and real launch remain unverified.");
    }


    private void inspectBox64Dependencies() {
        if (!"box64".equals(componentSpinner.getSelectedItem().toString())) {
            statusView.setText("Select the box64 component first.");
            return;
        }
        Object selected = versionsSpinner.getSelectedItem();
        if (selected == null || "(none installed)".contentEquals(selected.toString())) {
            statusView.setText("No installed Box64 package is selected.");
            return;
        }
        String version = selected.toString();
        File versionRoot = new File(new File(new File(requireContext().getFilesDir(),
                "nlee-runtimes"), "box64"), version);
        NleeBox64RuntimeLayout.Result layout = NleeBox64RuntimeLayout.inspect(versionRoot);
        if (!layout.valid) {
            statusView.setText("BLOCKED: Box64 package layout is invalid. " + layout.reason);
            return;
        }
        NleeRuntimeDependencyResolver.Result result =
                NleeRuntimeDependencyResolver.inspect(versionRoot, layout.executable,
                        java.util.Collections.<File>emptyList());
        StringBuilder report = new StringBuilder();
        report.append("Static dependency report for Box64 ").append(version)
                .append("\\nInterpreter: ").append(result.interpreterStatus)
                .append("\\nReady for static review: ").append(result.ready)
                .append("\\n\\nResolved (").append(result.resolved.size()).append("):");
        appendDependencyLines(report, result.resolved);
        report.append("\\n\\nMissing (").append(result.missing.size()).append("):");
        appendDependencyLines(report, result.missing);
        report.append("\\n\\nIncompatible (").append(result.incompatible.size()).append("):");
        appendDependencyLines(report, result.incompatible);
        report.append("\\n\\nUnsafe (").append(result.unsafe.size()).append("):");
        appendDependencyLines(report, result.unsafe);
        report.append("\\n\\nStatic package analysis only; Android linker namespaces, symbol versions, SELinux, and actual launch are not verified.")
                .append("\\nNo binary was executed and no Winlator container was changed.");
        report.append("\\n\\nGNU symbol-version requirements:");
        try {
            NleeElfSymbolVersions versions = NleeElfSymbolVersions.inspect(layout.executable);
            if (versions.requirements.isEmpty()) {
                report.append("\\n  (no section-based requirements found; section headers may be stripped)");
            } else {
                for (String requirement : versions.requirements) {
                    report.append("\\n  - ").append(requirement);
                }
            }
        } catch (Exception error) {
            report.append("\\n  (unavailable: ELF version metadata is malformed or unsupported)");
        }
        report.append("\\n\\nSection-based metadata only; stripped section headers or dynamic-tag-only metadata may not be reported. GLIBC/GLIBCXX/CXXABI labels are requirements, not proof of compatibility. Bionic is not a drop-in glibc replacement.");
        report.append("\\nNo binary was executed and no Winlator container was changed.");
        statusView.setText(report.toString());
    }

    private void appendDependencyLines(StringBuilder report, List<String> values) {
        if (values.isEmpty()) {
            report.append("\\n  (none)");
            return;
        }
        for (String value : values) report.append("\\n  - ").append(value);
    }

    private void activateSelectedVersion() {
        Object selected = versionsSpinner.getSelectedItem();
        if (selected == null || "(none installed)".contentEquals(selected.toString())) return;
        NleeRuntimeInstaller.Result result = NleeRuntimeInstaller.activateInstalledVersion(
                requireContext(), componentSpinner.getSelectedItem().toString(), selected.toString());
        statusView.setText(result.message + "\nPackage-store selection only; existing Winlator containers are unchanged.");
        refreshVersions();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != OPEN_PACKAGE_REQUEST || resultCode != Activity.RESULT_OK ||
                data == null || data.getData() == null) return;

        final Uri uri = data.getData();
        final String component = componentSpinner.getSelectedItem().toString();
        final String abi = abiSpinner.getSelectedItem().toString();
        final String version = versionInput.getText().toString().trim();
        final String sha = shaInput.getText().toString().trim();
        final String dependencyText = dependenciesInput.getText().toString().trim();
        if (version.isEmpty() || sha.isEmpty()) {
            statusView.setText("Enter a version and expected SHA-256 before selecting the package.");
            return;
        }
        statusView.setText("Copying, hashing, verifying and installing package…");
        Context appContext = requireContext().getApplicationContext();
        Executors.newSingleThreadExecutor().execute(() -> {
            File inputFile = new File(appContext.getCacheDir(), "nlee-import-" +
                    System.nanoTime() + ".tar.zst");
            NleeRuntimeInstaller.Result result = null;
            try {
                try (InputStream input = appContext.getContentResolver().openInputStream(uri);
                     FileOutputStream output = new FileOutputStream(inputFile)) {
                    if (input == null) throw new java.io.IOException("Unable to read selected package");
                    byte[] buffer = new byte[65536];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    output.getFD().sync();
                }
                ArrayList<String> dependencies = new ArrayList<>();
                if (!dependencyText.isEmpty()) {
                    for (String item : dependencyText.split(",")) {
                        String dependency = item.trim();
                        if (!dependency.isEmpty()) dependencies.add(dependency);
                    }
                }
                result = NleeRuntimeInstaller.installTarZst(appContext, inputFile, sha,
                        component, version, abi, "arm64-v8a", dependencies);
            } catch (Exception ignored) {
                // The UI reports a generic failure; detailed filesystem paths are not exposed.
            } finally {
                inputFile.delete();
            }
            final NleeRuntimeInstaller.Result completed = result;
            if (getActivity() != null) requireActivity().runOnUiThread(() -> {
                if (!isAdded() || statusView == null) return;
                statusView.setText(completed == null ?
                        "Package installation failed. Check the archive, checksum, metadata and storage." :
                        completed.message + "\nPackage-store only; Winlator containers still use their existing runtimes.");
                refreshVersions();
            });
        });
    }
}
