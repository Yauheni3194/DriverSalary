package by.kovalevskiy.driversalary.ui;

import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import by.kovalevskiy.driversalary.MainActivity;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.databinding.FragmentSettingsBinding;
import by.kovalevskiy.driversalary.service.BackupService;
import by.kovalevskiy.driversalary.service.CurrencyService;
import by.kovalevskiy.driversalary.service.LicenseManager;
import by.kovalevskiy.driversalary.service.SalaryService;
import by.kovalevskiy.driversalary.service.SettingsManager;

public class SettingsFragment extends Fragment {

    private FragmentSettingsBinding binding;
    private SettingsManager settingsManager;
    private BackupService backupService;
    private LicenseManager licenseManager;
    private SalaryService salaryService;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private static final String[] CURRENCIES = {"BYN", "EUR", "USD", "RUB"};

    private static final String[] RULE_TYPE_LABELS = {
            "Фиксированно в месяц",
            "За каждый рейс",
            "Процент (%)"
    };

    private static final String[] RULE_TYPES = {
            "FIXED_MONTH",
            "PER_TRIP",
            "PERCENT"
    };

    private final ActivityResultLauncher<String> exportJsonLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/json"), this::handleExportUri);

    private final ActivityResultLauncher<String[]> importJsonLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleImportUri);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSettingsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        AppDatabase db = AppDatabase.getInstance(requireContext());
        settingsManager = new SettingsManager(requireContext());
        backupService = new BackupService(db.appDao(), settingsManager);
        licenseManager = new LicenseManager(requireContext());
        salaryService = new SalaryService(db.appDao(), settingsManager);

        loadAllSettingsToUi();
        setupListeners();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null && settingsManager != null) {
            loadAllSettingsToUi();
        }
    }

    private void loadAllSettingsToUi() {
        binding.btnDefaultSalaryCurrency.setText(
                "Валюта расчёта по умолчанию: " + settingsManager.getSelectedSalaryCurrency() + " ▼"
        );
        renderBaseRatesSummary();

        double eurRate = settingsManager.getRateToByn("EUR");
        double usdRate = settingsManager.getRateToByn("USD");
        double rubRate100 = settingsManager.getRateToByn("RUB") * 100.0;

        binding.etRateEur.setText(String.format(Locale.US, "%.4f", eurRate));
        binding.etRateUsd.setText(String.format(Locale.US, "%.4f", usdRate));
        binding.etRateRub.setText(String.format(Locale.US, "%.4f", rubRate100));

        binding.switchAutoUpdateRates.setOnCheckedChangeListener(null);
        binding.switchAutoUpdateRates.setChecked(settingsManager.isAutoUpdateRatesEnabled());
        binding.switchAutoUpdateRates.setOnCheckedChangeListener((btn, isChecked) ->
                settingsManager.setAutoUpdateRatesEnabled(isChecked)
        );

        renderCustomRulesList();
        renderCountryRatesList();
        updateLicenseStatusUi();
        updateOutdatedOpenMonthsBanner();
    }

    private void renderBaseRatesSummary() {
        binding.cbKmRateEnabled.setOnCheckedChangeListener(null);
        binding.cbKmRateEnabled.setChecked(settingsManager.isDistanceEnabled());
        binding.cbKmRateEnabled.setOnCheckedChangeListener((btn, isChecked) -> {
            settingsManager.setDistanceEnabled(isChecked);
            salaryService.syncCurrentAndFutureOpenSalariesWithNewSettings();
updateOutdatedOpenMonthsBanner();
        });

        double kmVal = settingsManager.getTariffPerKmKopecks() / 100.0;
        String kmCur = settingsManager.getTariffPerKmCurrency();
        binding.tvKmRateSummary.setText(String.format(Locale.US, "Оплата за 1 км — %.2f %s", kmVal, kmCur));

        binding.cbIdleRateEnabled.setOnCheckedChangeListener(null);
        binding.cbIdleRateEnabled.setChecked(settingsManager.isIdleEnabled());
        binding.cbIdleRateEnabled.setOnCheckedChangeListener((btn, isChecked) -> {
            settingsManager.setIdleEnabled(isChecked);
            salaryService.syncCurrentAndFutureOpenSalariesWithNewSettings();
updateOutdatedOpenMonthsBanner();
        });

        double idleVal = settingsManager.getIdleRateKopecks() / 100.0;
        String idleCur = settingsManager.getIdleRateCurrency();
        int freeDays = settingsManager.getFreeIdleDays();
        String startDayText = (freeDays <= 0)
                ? "с 1-го дня"
                : ("с " + (freeDays + 1) + "-го дня, беспл.: " + freeDays);
        binding.tvIdleRateSummary.setText(String.format(Locale.US,
                "Оплата простоя — %.2f %s / день (%s)", idleVal, idleCur, startDayText));
    }
    private void setupListeners() {
        binding.btnDefaultSalaryCurrency.setOnClickListener(v -> showDefaultCurrencyDialog());
        binding.btnEditKmRate.setOnClickListener(v -> showEditKmRateDialog());
        binding.btnEditIdleRate.setOnClickListener(v -> showEditIdleRateDialog());

        binding.btnAddCustomRule.setOnClickListener(v -> showCustomRuleDialog(null, -1));

        binding.btnAddCountryRate.setOnClickListener(v -> showCountryRateDialog(null));

        binding.btnFetchNbrb.setOnClickListener(v -> {
            binding.btnFetchNbrb.setEnabled(false);
            CurrencyService.fetchNbrbRates(settingsManager, new CurrencyService.OnRatesUpdatedListener() {
                @Override
                public void onSuccess(double eur, double usd, double rub100) {
                    if (!isAdded()) return;
                    requireActivity().runOnUiThread(() -> {
                        binding.btnFetchNbrb.setEnabled(true);
                        salaryService.syncCurrentAndFutureOpenSalariesWithNewSettings();
updateOutdatedOpenMonthsBanner();
                        loadAllSettingsToUi();
                        Toast.makeText(requireContext(), "Курсы НБРБ обновлены", Toast.LENGTH_SHORT).show();
                    });
                }

                @Override
                public void onError(String message) {
                    if (!isAdded()) return;
                    requireActivity().runOnUiThread(() -> {
                        binding.btnFetchNbrb.setEnabled(true);
                        Toast.makeText(requireContext(), "Ошибка загрузки курсов: " + message, Toast.LENGTH_LONG).show();
                    });
                }
            });
        });

        binding.btnSaveRatesManual.setOnClickListener(v -> saveCurrencyRatesManual());

        binding.btnOpenConverter.setOnClickListener(v -> showCurrencyConverterDialog());

        binding.btnExportBackup.setOnClickListener(v -> {
            String fileName = "driver_salary_backup_" + LocalDate.now() + ".json";
            exportJsonLauncher.launch(fileName);
        });

        binding.btnImportBackup.setOnClickListener(v ->
                importJsonLauncher.launch(new String[]{"application/json", "*/*"})
        );

        binding.btnSelectiveDelete.setOnClickListener(v -> showSelectiveDeleteDialog());

        binding.btnActivateLicense.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).showActivationDialog(true, this::updateLicenseStatusUi);
            }
        });

        binding.btnContactDeveloper.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).showContactDeveloperDialog();
            }
        });
    }

    private void showDefaultCurrencyDialog() {
        String current = settingsManager.getSelectedSalaryCurrency();
        int checkedIdx = 0;
        for (int i = 0; i < CURRENCIES.length; i++) {
            if (CURRENCIES[i].equalsIgnoreCase(current)) {
                checkedIdx = i;
                break;
            }
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Валюта расчёта (пересчитает открытые месяцы)")
                .setSingleChoiceItems(CURRENCIES, checkedIdx, (dialog, which) -> {
                    String picked = CURRENCIES[which];
                    settingsManager.setSelectedSalaryCurrency(picked);
                    salaryService.convertAllOpenSalariesToCurrency(picked);
                    binding.btnDefaultSalaryCurrency.setText("Валюта расчёта по умолчанию: " + picked + " ▼");
                    dialog.dismiss();
                    Toast.makeText(requireContext(), "Валюта расчёта: " + picked, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }
    private void showEditKmRateDialog() {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, 0);

        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        EditText etAmount = new EditText(requireContext());
        etAmount.setHint("Ставка за 1 км");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etAmount.setText(String.format(Locale.US, "%.2f", settingsManager.getTariffPerKmKopecks() / 100.0));
        etAmount.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Spinner spCurrency = new Spinner(requireContext());
        spCurrency.setAdapter(new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, CURRENCIES));
        selectCurrencyInSpinner(spCurrency, settingsManager.getTariffPerKmCurrency());

        row.addView(etAmount);
        row.addView(spCurrency);
        layout.addView(row);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Оплата за 1 км")
                .setView(layout)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String raw = etAmount.getText().toString().trim().replace(',', '.');
                    double val = 0.0;
                    if (!raw.isEmpty()) {
                        try {
                            val = Double.parseDouble(raw);
                        } catch (NumberFormatException e) {
                            Toast.makeText(requireContext(), "Некорректная сумма", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    long kopecks = Math.max(0L, Math.round(val * 100));
                    String curr = CURRENCIES[spCurrency.getSelectedItemPosition()];
                    settingsManager.setTariffPerKmKopecks(kopecks);
                    settingsManager.setTariffPerKmCurrency(curr);
                    if (kopecks > 0) {
                        settingsManager.setDistanceEnabled(true);
                    }
                    salaryService.syncCurrentAndFutureOpenSalariesWithNewSettings();
updateOutdatedOpenMonthsBanner();
                    renderBaseRatesSummary();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showEditIdleRateDialog() {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, 0);

        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        EditText etAmount = new EditText(requireContext());
        etAmount.setHint("Ставка за день простоя");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etAmount.setText(String.format(Locale.US, "%.2f", settingsManager.getIdleRateKopecks() / 100.0));
        etAmount.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Spinner spCurrency = new Spinner(requireContext());
        spCurrency.setAdapter(new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, CURRENCIES));
        selectCurrencyInSpinner(spCurrency, settingsManager.getIdleRateCurrency());

        row.addView(etAmount);
        row.addView(spCurrency);
        layout.addView(row);

        TextView tvStartLabel = new TextView(requireContext());
        tvStartLabel.setText("С какого дня простоя начислять оплату (1 = с 1-го дня, 2 = со 2-го дня и т.д.):");
        tvStartLabel.setPadding(0, pad, 0, 4);
        tvStartLabel.setTextSize(13f);
        layout.addView(tvStartLabel);

        EditText etStartDay = new EditText(requireContext());
        etStartDay.setHint("День начала оплаты (1 = с первого дня)");
        etStartDay.setInputType(InputType.TYPE_CLASS_NUMBER);
        etStartDay.setText(String.valueOf(settingsManager.getFreeIdleDays() + 1));
        layout.addView(etStartDay);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Оплата простоя")
                .setView(layout)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String raw = etAmount.getText().toString().trim().replace(',', '.');
                    double val = 0.0;
                    if (!raw.isEmpty()) {
                        try {
                            val = Double.parseDouble(raw);
                        } catch (NumberFormatException e) {
                            Toast.makeText(requireContext(), "Некорректная ставка", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    int startDay = 1;
                    String dayRaw = etStartDay.getText().toString().trim();
                    if (!dayRaw.isEmpty()) {
                        try {
                            startDay = Math.max(1, Integer.parseInt(dayRaw));
                        } catch (NumberFormatException e) {
                            Toast.makeText(requireContext(), "Некорректный день", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    long kopecks = Math.max(0L, Math.round(val * 100));
                    String curr = CURRENCIES[spCurrency.getSelectedItemPosition()];
                    settingsManager.setIdleRateKopecks(kopecks);
                    settingsManager.setIdleRateCurrency(curr);
                    settingsManager.setFreeIdleDays(startDay - 1);
                    salaryService.syncCurrentAndFutureOpenSalariesWithNewSettings();
updateOutdatedOpenMonthsBanner();
                    renderBaseRatesSummary();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }
    private void renderCustomRulesList() {
        LinearLayout container = binding.layoutCustomRulesContainer;
        container.removeAllViews();
        List<SettingsManager.CustomFormulaRule> rules = settingsManager.getCustomFormulaRules();
        binding.tvNoCustomRules.setVisibility(rules.isEmpty() ? View.VISIBLE : View.GONE);
        int padV = (int) (4 * getResources().getDisplayMetrics().density);

        for (int i = 0; i < rules.size(); i++) {
            final int index = i;
            SettingsManager.CustomFormulaRule rule = rules.get(i);

            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, padV, 0, padV);

            CheckBox cbEnabled = new CheckBox(requireContext());
            cbEnabled.setChecked(rule.isEnabled);
            cbEnabled.setOnCheckedChangeListener((btn, isChecked) -> {
                List<SettingsManager.CustomFormulaRule> current = settingsManager.getCustomFormulaRules();
                if (index >= 0 && index < current.size()) {
                    current.get(index).isEnabled = isChecked;
                    settingsManager.saveCustomFormulaRules(current);
                    salaryService.syncCurrentAndFutureOpenSalariesWithNewSettings();
updateOutdatedOpenMonthsBanner();
                }
            });

            TextView tvInfo = new TextView(requireContext());
            tvInfo.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tvInfo.setTypeface(null, Typeface.BOLD);
            tvInfo.setTextSize(14f);

            String sign = rule.isAddition ? "+" : "−";
            if ("PERCENT".equals(rule.type)) {
                String baseDesc = resolvePercentBaseLabel(rule.percentBase, rules);
                tvInfo.setText(String.format(Locale.US, "%s — %s%.2f%% (%s)",
                        rule.name, sign, rule.value, baseDesc));
            } else {
                String periodLabel = "PER_TRIP".equals(rule.type) ? "за каждый рейс" : "в месяц";
                tvInfo.setText(String.format(Locale.US, "%s — %s%.2f %s (%s)",
                        rule.name, sign, rule.value, rule.currency, periodLabel));
            }

            MaterialButton btnEdit = new MaterialButton(requireContext(), null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnEdit.setText("✎");
            btnEdit.setMinimumWidth(0);
            btnEdit.setMinWidth(0);
            btnEdit.setOnClickListener(v -> showCustomRuleDialog(rule, index));

            MaterialButton btnDel = new MaterialButton(requireContext(), null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnDel.setText("✕");
            btnDel.setMinimumWidth(0);
            btnDel.setMinWidth(0);
            btnDel.setOnClickListener(v -> {
                List<SettingsManager.CustomFormulaRule> updated = settingsManager.getCustomFormulaRules();
                if (index >= 0 && index < updated.size()) {
                    String deletedId = updated.get(index).id;
                    String deletedName = updated.get(index).name;
                    updated.remove(index);

                    int beforeCleanup = updated.size();
                    String refTarget = "RULE:" + deletedId;
                    updated.removeIf(r -> "PERCENT".equals(r.type) && refTarget.equals(r.percentBase));
                    int removedDependents = beforeCleanup - updated.size();

                    settingsManager.saveCustomFormulaRules(updated);
                    salaryService.syncCurrentAndFutureOpenSalariesWithNewSettings();
updateOutdatedOpenMonthsBanner();
                    renderCustomRulesList();

                    if (removedDependents > 0) {
                        Toast.makeText(requireContext(),
                                "Удалено: «" + deletedName + "» и зависимые проценты (" + removedDependents + " шт.)",
                                Toast.LENGTH_SHORT).show();
                    }
                }
            });

            row.addView(cbEnabled);
            row.addView(tvInfo);
            row.addView(btnEdit);
            row.addView(btnDel);
            container.addView(row);
        }
    }

    private String resolvePercentBaseLabel(String pBase, List<SettingsManager.CustomFormulaRule> allRules) {
        if (pBase == null || "ALL_NO_RECEIPTS".equals(pBase)) return "от начислений без чеков";
        if ("DISTANCE".equals(pBase)) return "от пробега";
        if ("DAILY".equals(pBase)) return "от суточных";
        if ("IDLE".equals(pBase)) return "от простоя";
        if (pBase.startsWith("RULE:")) {
            String refId = pBase.substring(5);
            for (SettingsManager.CustomFormulaRule r : allRules) {
                if (r.id.equals(refId)) return "от: " + r.name;
            }
            return "от пункта";
        }
        return "от начислений без чеков";
    }
    private void showCustomRuleDialog(@Nullable SettingsManager.CustomFormulaRule existingRule, int editIndex) {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, 0);

        EditText etTitle = new EditText(requireContext());
        etTitle.setHint("Название (напр. Оклад, Премия, Налог)");
        if (existingRule != null) etTitle.setText(existingRule.name);
        layout.addView(etTitle);

        Spinner spType = new Spinner(requireContext());
        spType.setAdapter(new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, RULE_TYPE_LABELS));
        if (existingRule != null) {
            if ("PER_TRIP".equals(existingRule.type)) spType.setSelection(1);
            else if ("PERCENT".equals(existingRule.type)) spType.setSelection(2);
            else spType.setSelection(0);
        }
        layout.addView(spType);

        LinearLayout valRow = new LinearLayout(requireContext());
        valRow.setOrientation(LinearLayout.HORIZONTAL);
        valRow.setGravity(Gravity.CENTER_VERTICAL);

        EditText etValue = new EditText(requireContext());
        etValue.setHint("Сумма");
        etValue.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etValue.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (existingRule != null) {
            etValue.setText(String.format(Locale.US, "%.2f", existingRule.value));
        }

        Spinner spCurrency = new Spinner(requireContext());
        spCurrency.setAdapter(new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, CURRENCIES));
        selectCurrencyInSpinner(spCurrency, existingRule != null ? existingRule.currency : "BYN");

        valRow.addView(etValue);
        valRow.addView(spCurrency);
        layout.addView(valRow);

        LinearLayout percentBaseBox = new LinearLayout(requireContext());
        percentBaseBox.setOrientation(LinearLayout.VERTICAL);
        percentBaseBox.setPadding(0, (int) (8 * getResources().getDisplayMetrics().density), 0, 0);

        TextView tvBaseLabel = new TextView(requireContext());
        tvBaseLabel.setText("От чего считать процент:");
        tvBaseLabel.setTextSize(13f);
        percentBaseBox.addView(tvBaseLabel);

        final List<String> baseCodes = new ArrayList<String>();
        final List<String> baseLabels = new ArrayList<String>();

        baseCodes.add("ALL_NO_RECEIPTS");
        baseLabels.add("От всех начислений (без чеков)");

        if (settingsManager.isDistanceEnabled() && settingsManager.getTariffPerKmKopecks() > 0) {
            baseCodes.add("DISTANCE");
            baseLabels.add("От оплаты за пробег");
        }
        if (!settingsManager.getAllCountryRates().isEmpty()) {
            baseCodes.add("DAILY");
            baseLabels.add("От суточных");
        }
        if (settingsManager.isIdleEnabled() && settingsManager.getIdleRateKopecks() > 0) {
            baseCodes.add("IDLE");
            baseLabels.add("От оплаты простоя");
        }

        for (SettingsManager.CustomFormulaRule r : settingsManager.getCustomFormulaRules()) {
            if (!r.isEnabled || "PERCENT".equals(r.type)) continue;
            if (existingRule != null && existingRule.id.equals(r.id)) continue;
            baseCodes.add("RULE:" + r.id);
            baseLabels.add("От: " + r.name);
        }

        Spinner spPercentBase = new Spinner(requireContext());
        spPercentBase.setAdapter(new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, baseLabels));
        if (existingRule != null && existingRule.percentBase != null) {
            int idx = baseCodes.indexOf(existingRule.percentBase);
            if (idx >= 0) spPercentBase.setSelection(idx);
        }
        percentBaseBox.addView(spPercentBase);
        layout.addView(percentBaseBox);

        spType.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                boolean isPercent = (pos == 2);
                etValue.setHint(isPercent ? "Процент (например 13)" : "Сумма");
                spCurrency.setVisibility(isPercent ? View.GONE : View.VISIBLE);
                percentBaseBox.setVisibility(isPercent ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        CheckBox cbDeduction = new CheckBox(requireContext());
        cbDeduction.setText("Это удержание (вычитать из зарплаты)");
        if (existingRule != null) cbDeduction.setChecked(!existingRule.isAddition);
        layout.addView(cbDeduction);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(existingRule == null ? "Новый пункт конструктора" : "Редактировать пункт")
                .setView(layout)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String title = etTitle.getText().toString().trim();
                    String rawVal = etValue.getText().toString().trim().replace(',', '.');
                    if (title.isEmpty() || rawVal.isEmpty()) {
                        Toast.makeText(requireContext(), "Заполните название и значение", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    double parsed;
                    try {
                        parsed = Double.parseDouble(rawVal);
                    } catch (NumberFormatException e) {
                        Toast.makeText(requireContext(), "Некорректное число", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String type = RULE_TYPES[spType.getSelectedItemPosition()];
                    String curr = CURRENCIES[spCurrency.getSelectedItemPosition()];
                    String pBase = baseCodes.get(spPercentBase.getSelectedItemPosition());
                    boolean isAddition = !cbDeduction.isChecked();
                    boolean isEnabled = existingRule == null || existingRule.isEnabled;
                    List<SettingsManager.CustomFormulaRule> list = settingsManager.getCustomFormulaRules();
                    SettingsManager.CustomFormulaRule updatedRule = new SettingsManager.CustomFormulaRule(
                            existingRule != null ? existingRule.id : UUID.randomUUID().toString(),
                            title,
                            type,
                            isAddition,
                            Math.max(0.0, parsed),
                            curr,
                            pBase,
                            isEnabled
                    );
                    if (existingRule != null && editIndex >= 0 && editIndex < list.size()) {
                        list.set(editIndex, updatedRule);
                    } else {
                        list.add(updatedRule);
                    }
                    settingsManager.saveCustomFormulaRules(list);
                    salaryService.syncCurrentAndFutureOpenSalariesWithNewSettings();
updateOutdatedOpenMonthsBanner();
                    renderCustomRulesList();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }
    private void renderCountryRatesList() {
        LinearLayout container = binding.layoutCountryRatesContainer;
        container.removeAllViews();
        List<SettingsManager.CountryRate> list = settingsManager.getAllCountryRates();
        binding.tvNoCountryRates.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        int padV = (int) (6 * getResources().getDisplayMetrics().density);
        for (SettingsManager.CountryRate rate : list) {
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, padV, 0, padV);
            TextView tvCountry = new TextView(requireContext());
            tvCountry.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tvCountry.setTypeface(null, Typeface.BOLD);
            tvCountry.setText(String.format(Locale.US, "%s — %.2f %s / день",
                    rate.country, rate.dailyKopecks / 100.0, rate.currency));
            MaterialButton btnEdit = new MaterialButton(requireContext(), null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnEdit.setText("✎");
            btnEdit.setMinimumWidth(0);
            btnEdit.setMinWidth(0);
            btnEdit.setOnClickListener(v -> showCountryRateDialog(rate));
            MaterialButton btnDel = new MaterialButton(requireContext(), null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnDel.setText("✕");
            btnDel.setMinimumWidth(0);
            btnDel.setMinWidth(0);
            btnDel.setOnClickListener(v -> {
                settingsManager.removeCountryRate(rate.country, rate.currency);
                salaryService.syncCurrentAndFutureOpenSalariesWithNewSettings();
updateOutdatedOpenMonthsBanner();
                renderCountryRatesList();
            });
            row.addView(tvCountry);
            row.addView(btnEdit);
            row.addView(btnDel);
            container.addView(row);
        }
    }

    private void showCountryRateDialog(@Nullable SettingsManager.CountryRate existingRate) {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, 0);
        EditText etCountry = new EditText(requireContext());
        etCountry.setHint("Страна (например: Польша, Германия, РФ)");
        if (existingRate != null) {
            etCountry.setText(existingRate.country);
        }
        layout.addView(etCountry);
        LinearLayout rateRow = new LinearLayout(requireContext());
        rateRow.setOrientation(LinearLayout.HORIZONTAL);
        EditText etAmount = new EditText(requireContext());
        etAmount.setHint("Суточные в день");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etAmount.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (existingRate != null) {
            etAmount.setText(String.format(Locale.US, "%.2f", existingRate.dailyKopecks / 100.0));
        }
        Spinner spCurrency = new Spinner(requireContext());
        spCurrency.setAdapter(new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, CURRENCIES));
        selectCurrencyInSpinner(spCurrency, existingRate != null ? existingRate.currency : "EUR");
        rateRow.addView(etAmount);
        rateRow.addView(spCurrency);
        layout.addView(rateRow);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(existingRate == null ? "Добавить страну" : "Редактировать ставку")
                .setView(layout)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String country = etCountry.getText().toString().trim();
                    String raw = etAmount.getText().toString().trim().replace(',', '.');
                    if (country.isEmpty() || raw.isEmpty()) {
                        Toast.makeText(requireContext(), "Укажите страну и ставку", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    double val;
                    try {
                        val = Double.parseDouble(raw);
                    } catch (NumberFormatException e) {
                        Toast.makeText(requireContext(), "Некорректная ставка", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String curr = CURRENCIES[spCurrency.getSelectedItemPosition()];
                    if (existingRate != null && (!existingRate.country.equalsIgnoreCase(country)
                            || !existingRate.currency.equalsIgnoreCase(curr))) {
                        settingsManager.removeCountryRate(existingRate.country, existingRate.currency);
                    }
                    settingsManager.setCountryDailyRate(country, curr, Math.round(val * 100));
                    salaryService.syncCurrentAndFutureOpenSalariesWithNewSettings();
updateOutdatedOpenMonthsBanner();
                    renderCountryRatesList();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void saveCurrencyRatesManual() {
        try {
            double eur = parseDoubleField(binding.etRateEur, 0.0);
            double usd = parseDoubleField(binding.etRateUsd, 0.0);
            double rub100 = parseDoubleField(binding.etRateRub, 0.0);
            if (eur > 0) settingsManager.setRateToByn("EUR", eur);
            if (usd > 0) settingsManager.setRateToByn("USD", usd);
            if (rub100 > 0) settingsManager.setRateToByn("RUB", rub100 / 100.0);
            settingsManager.setRatesLastUpdated("Вручную от " + LocalDate.now());
            salaryService.syncCurrentAndFutureOpenSalariesWithNewSettings();
updateOutdatedOpenMonthsBanner();
            loadAllSettingsToUi();
            Toast.makeText(requireContext(), "Курсы валют сохранены вручную", Toast.LENGTH_SHORT).show();
        } catch (NumberFormatException e) {
            Toast.makeText(requireContext(), "Проверьте формат курсов", Toast.LENGTH_SHORT).show();
        }
    }
    private void showCurrencyConverterDialog() {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, 0);
        EditText etInput = new EditText(requireContext());
        etInput.setHint("Введите сумму (например 100)");
        etInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etInput.setText("100");
        layout.addView(etInput);
        LinearLayout spinnersRow = new LinearLayout(requireContext());
        spinnersRow.setOrientation(LinearLayout.HORIZONTAL);
        Spinner spFrom = new Spinner(requireContext());
        spFrom.setAdapter(new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, CURRENCIES));
        spFrom.setSelection(1);
        Spinner spTo = new Spinner(requireContext());
        spTo.setAdapter(new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, CURRENCIES));
        spTo.setSelection(0);
        spinnersRow.addView(spFrom);
        spinnersRow.addView(spTo);
        layout.addView(spinnersRow);
        TextView tvResult = new TextView(requireContext());
        tvResult.setPadding(0, pad, 0, 0);
        tvResult.setTextSize(18f);
        tvResult.setTypeface(null, Typeface.BOLD);
        layout.addView(tvResult);
        Runnable recalc = () -> {
            String raw = etInput.getText().toString().trim().replace(',', '.');
            if (raw.isEmpty()) {
                tvResult.setText("0.00");
                return;
            }
            try {
                double amount = Double.parseDouble(raw);
                String from = CURRENCIES[spFrom.getSelectedItemPosition()];
                String to = CURRENCIES[spTo.getSelectedItemPosition()];
                long convertedKopecks = settingsManager.convertKopecks(Math.round(amount * 100), from, to);
                tvResult.setText(String.format(Locale.US, "= %.2f %s", convertedKopecks / 100.0, to));
            } catch (NumberFormatException e) {
                tvResult.setText("Некорректное число");
            }
        };
        etInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                recalc.run();
            }
            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        AdapterView.OnItemSelectedListener itemListener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                recalc.run();
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        };
        spFrom.setOnItemSelectedListener(itemListener);
        spTo.setOnItemSelectedListener(itemListener);
        recalc.run();
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Конвертер валют (по курсам приложения)")
                .setView(layout)
                .setPositiveButton("Закрыть", null)
                .show();
    }

    private void handleExportUri(@Nullable Uri uri) {
        if (uri == null) return;
        executor.execute(() -> {
            try {
                String json = backupService.exportToJson();
                try (OutputStream os = requireContext().getContentResolver().openOutputStream(uri)) {
                    if (os != null) {
                        os.write(json.getBytes(StandardCharsets.UTF_8));
                    }
                }
                if (isAdded()) {
                    requireActivity().runOnUiThread(() ->
                            Toast.makeText(requireContext(), "Резервная копия сохранена", Toast.LENGTH_SHORT).show()
                    );
                }
            } catch (Exception e) {
                if (isAdded()) {
                    requireActivity().runOnUiThread(() ->
                            Toast.makeText(requireContext(), "Ошибка экспорта: " + e.getMessage(), Toast.LENGTH_LONG).show()
                    );
                }
            }
        });
    }

    private void handleImportUri(@Nullable Uri uri) {
        if (uri == null) return;
        executor.execute(() -> {
            try {
                StringBuilder sb = new StringBuilder();
                try (InputStream is = requireContext().getContentResolver().openInputStream(uri);
                     BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line).append('\n');
                    }
                }
                String summary = backupService.importFromJson(sb.toString());
                if (isAdded()) {
                    requireActivity().runOnUiThread(() -> {
                        loadAllSettingsToUi();
                        Toast.makeText(requireContext(), summary, Toast.LENGTH_LONG).show();
                    });
                }
            } catch (Exception e) {
                if (isAdded()) {
                    requireActivity().runOnUiThread(() ->
                            Toast.makeText(requireContext(), "Ошибка импорта: " + e.getMessage(), Toast.LENGTH_LONG).show()
                    );
                }
            }
        });
    }
    private void showSelectiveDeleteDialog() {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, 0);
        String[] modes = {
                "За конкретный месяц",
                "За конкретный год",
                "За всё время"
        };
        Spinner spMode = new Spinner(requireContext());
        spMode.setAdapter(new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, modes));
        layout.addView(spMode);
        int startYear = 2026;
        int endYear = Math.max(YearMonth.now().getYear(), startYear) + 1;
        List<String> yearsList = new ArrayList<String>();
        for (int y = startYear; y <= endYear; y++) {
            yearsList.add(String.valueOf(y));
        }
        String[] monthNames = {
                "01 — Январь", "02 — Февраль", "03 — Март", "04 — Апрель",
                "05 — Май", "06 — Июнь", "07 — Июль", "08 — Август",
                "09 — Сентябрь", "10 — Октябрь", "11 — Ноябрь", "12 — Декабрь"
        };
        LinearLayout datePickRow = new LinearLayout(requireContext());
        datePickRow.setOrientation(LinearLayout.HORIZONTAL);
        Spinner spYear = new Spinner(requireContext());
        spYear.setAdapter(new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, yearsList));
        int curYearIdx = yearsList.indexOf(String.valueOf(YearMonth.now().getYear()));
        if (curYearIdx >= 0) spYear.setSelection(curYearIdx);
        spYear.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Spinner spMonth = new Spinner(requireContext());
        spMonth.setAdapter(new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, monthNames));
        spMonth.setSelection(YearMonth.now().getMonthValue() - 1);
        spMonth.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f));
        datePickRow.addView(spYear);
        datePickRow.addView(spMonth);
        layout.addView(datePickRow);
        spMode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (pos == 0) {
                    datePickRow.setVisibility(View.VISIBLE);
                    spYear.setVisibility(View.VISIBLE);
                    spMonth.setVisibility(View.VISIBLE);
                } else if (pos == 1) {
                    datePickRow.setVisibility(View.VISIBLE);
                    spYear.setVisibility(View.VISIBLE);
                    spMonth.setVisibility(View.GONE);
                } else {
                    datePickRow.setVisibility(View.GONE);
                }
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        CheckBox cbTrips = new CheckBox(requireContext());
        cbTrips.setText("Удалить рейсы");
        cbTrips.setChecked(true);
        CheckBox cbReceipts = new CheckBox(requireContext());
        cbReceipts.setText("Удалить чеки");
        cbReceipts.setChecked(true);
        CheckBox cbSalaries = new CheckBox(requireContext());
        cbSalaries.setText("Удалить сохранённые ведомости");
        cbSalaries.setChecked(false);
        CheckBox cbSettings = new CheckBox(requireContext());
        cbSettings.setText("Сбросить настройки ставок и формулы");
        cbSettings.setChecked(false);
        layout.addView(cbTrips);
        layout.addView(cbReceipts);
        layout.addView(cbSalaries);
        layout.addView(cbSettings);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Выборочная очистка данных")
                .setView(layout)
                .setPositiveButton("Очистить", (d, w) -> {
                    int pos = spMode.getSelectedItemPosition();
                    String pickedYear = yearsList.get(spYear.getSelectedItemPosition());
                    String pickedMonth = String.format(Locale.US, "%02d", spMonth.getSelectedItemPosition() + 1);
                    String periodPrefix;
                    String periodHumanText;
                    if (pos == 0) {
                        periodPrefix = pickedYear + "-" + pickedMonth;
                        periodHumanText = "за " + monthNames[spMonth.getSelectedItemPosition()].substring(5) + " " + pickedYear;
                    } else if (pos == 1) {
                        periodPrefix = pickedYear;
                        periodHumanText = "за " + pickedYear + " год";
                    } else {
                        periodPrefix = null;
                        periodHumanText = "за всё время";
                    }
                    boolean delTrips = cbTrips.isChecked();
                    boolean delReceipts = cbReceipts.isChecked();
                    boolean delSalaries = cbSalaries.isChecked();
                    boolean delSettings = cbSettings.isChecked();
                    if (!delTrips && !delReceipts && !delSalaries && !delSettings) {
                        Toast.makeText(requireContext(), "Ничего не выбрано", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    new MaterialAlertDialogBuilder(requireContext())
                            .setTitle("Подтверждение")
                            .setMessage("Выбранные данные (" + periodHumanText + ") будут удалены безвозвратно. Продолжить?")
                            .setPositiveButton("Да, удалить", (d2, w2) -> executor.execute(() -> {
                                String resultMsg = backupService.deleteSelective(
                                        periodPrefix, delTrips, delReceipts, delSalaries, delSettings
                                );
                                if (isAdded()) {
                                    requireActivity().runOnUiThread(() -> {
                                        loadAllSettingsToUi();
                                        Toast.makeText(requireContext(), resultMsg, Toast.LENGTH_LONG).show();
                                    });
                                }
                            }))
                            .setNegativeButton("Отмена", null)
                            .show();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }
    private void selectCurrencyInSpinner(Spinner spinner, String currency) {
        if (currency == null) return;
        for (int i = 0; i < CURRENCIES.length; i++) {
            if (CURRENCIES[i].equalsIgnoreCase(currency.trim())) {
                spinner.setSelection(i);
                return;
            }
        }
    }

    private void updateLicenseStatusUi() {
        if (binding == null) return;
        String versionName = "2.3.0";
        try {
            android.content.pm.PackageInfo pInfo = requireContext()
                    .getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0);
            if (pInfo != null && pInfo.versionName != null && !pInfo.versionName.isEmpty()) {
                versionName = pInfo.versionName;
            }
        } catch (Exception ignored) {
        }

        String statusLine;
        if (licenseManager.isActivated()) {
            statusLine = "Статус: Полная версия активирована ✓";
        } else {
            int daysLeft = licenseManager.getRemainingTrialDays();
            statusLine = "Статус: Пробный период (осталось дн.: " + daysLeft + ")";
        }
        binding.tvLicenseStatus.setText(statusLine + "\nВерсия приложения: " + versionName);
    }

    private double parseDoubleField(EditText editText, double fallback) {
        if (editText == null || editText.getText() == null) return fallback;
        String raw = editText.getText().toString().trim().replace(',', '.');
        if (raw.isEmpty()) return fallback;
        return Double.parseDouble(raw);
    }

    private void updateOutdatedOpenMonthsBanner() {
        if (binding == null) return;
        List<String> outdated = salaryService.getOpenMonthsWithOutdatedRules();
        if (outdated.isEmpty()) {
            binding.layoutOutdatedOpenMonthsNotice.setVisibility(View.GONE);
            return;
        }

        List<String> formatted = new ArrayList<String>();
        java.time.format.DateTimeFormatter fmt =
                java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", new Locale("ru"));
        for (String ymStr : outdated) {
            try {
                YearMonth ym = YearMonth.parse(ymStr);
                String raw = ym.format(fmt);
                formatted.add(raw.substring(0, 1).toUpperCase(Locale.getDefault()) + raw.substring(1));
            } catch (Exception e) {
                formatted.add(ymStr);
            }
        }

        binding.tvOutdatedOpenMonthsText.setText(
                "Есть открытые ведомости со старыми правилами: " + String.join(", ", formatted)
        );
        binding.layoutOutdatedOpenMonthsNotice.setVisibility(View.VISIBLE);

        binding.btnRecalculateAllOpenMonths.setOnClickListener(v -> {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Пересчитать открытые месяцы?")
                    .setMessage("Все открытые ведомости (" + String.join(", ", formatted) +
                            ") будут пересчитаны по текущим правилам и курсам.\n\nВернуть прежние ставки будет невозможно.")
                    .setPositiveButton("Пересчитать", (d, w) -> {
                        int updatedCount = salaryService.recalculateAllOpenMonthsWithCurrentSettings();
                        updateOutdatedOpenMonthsBanner();
                        Toast.makeText(requireContext(),
                                "Пересчитано ведомостей: " + updatedCount,
                                Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}