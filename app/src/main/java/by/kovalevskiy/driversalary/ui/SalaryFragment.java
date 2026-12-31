package by.kovalevskiy.driversalary.ui;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import by.kovalevskiy.driversalary.data.dao.AppDao;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.data.entity.Salary;
import by.kovalevskiy.driversalary.databinding.FragmentSalaryBinding;
import by.kovalevskiy.driversalary.service.CurrencyService;
import by.kovalevskiy.driversalary.service.SalaryService;
import by.kovalevskiy.driversalary.service.SettingsManager;

public class SalaryFragment extends Fragment {

    private FragmentSalaryBinding binding;
    private AppDao dao;
    private SettingsManager settingsManager;
    private SalaryService salaryService;

    private YearMonth selectedMonth = YearMonth.now();
    private String selectedCurrency = "BYN";
    private boolean ignoreActiveTripForCurrentMonth = false;
    private SalaryService.SalaryBreakdown lastBreakdown;
    private List<SalaryHistoryFragment.PaymentRecord> currentMonthPayments = new ArrayList<SalaryHistoryFragment.PaymentRecord>();
    private boolean currentMonthClosed = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSalaryBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        AppDatabase db = AppDatabase.getInstance(requireContext());
        dao = db.appDao();
        settingsManager = new SettingsManager(requireContext());
        salaryService = new SalaryService(dao, settingsManager);

        getParentFragmentManager().setFragmentResultListener(
                "salary_history_changed",
                getViewLifecycleOwner(),
                (requestKey, result) -> {
                    String openMonth = result.getString("open_month", "");
                    if (!openMonth.isEmpty()) {
                        try {
                            selectedMonth = YearMonth.parse(openMonth);
                            ignoreActiveTripForCurrentMonth = false;
                            updateMonthLabel();
                        } catch (Exception ignored) {
                        }
                    }
                    refreshAllUi();
                }
        );

        selectedCurrency = settingsManager.getSelectedSalaryCurrency();
        updateMonthLabel();
        updateCurrencyButtonLabel();

        binding.btnPrevSalaryMonth.setOnClickListener(v -> {
            selectedMonth = selectedMonth.minusMonths(1);
            ignoreActiveTripForCurrentMonth = false;
            updateMonthLabel();
            runCalculation();
        });

        binding.btnNextSalaryMonth.setOnClickListener(v -> {
            selectedMonth = selectedMonth.plusMonths(1);
            ignoreActiveTripForCurrentMonth = false;
            updateMonthLabel();
            runCalculation();
        });

        binding.btnPickSalaryMonth.setOnClickListener(v -> showYearMonthDialog());
        binding.btnPickSalaryCurrency.setOnClickListener(v -> showCurrencyPickerDialog());

        binding.btnCalcWithoutActiveTrip.setOnClickListener(v -> {
            ignoreActiveTripForCurrentMonth = true;
            runCalculation();
        });

        binding.btnDismissReopenedNotice.setOnClickListener(v -> {
            settingsManager.clearAllReopenedMonths();
            updateReopenedMonthsBanner();
        });

        binding.btnRecalculateNewRules.setOnClickListener(v -> confirmRecalculateWithNewRules());

        binding.btnOpenMonthTrips.setOnClickListener(v -> {
            MonthTripsBreakdownFragment frag = MonthTripsBreakdownFragment.newInstance(
                    selectedMonth.toString(),
                    selectedCurrency
            );
            frag.show(getParentFragmentManager(), "month_trips_breakdown");
        });

        binding.btnAddMonthPayment.setOnClickListener(v -> showAddMonthPaymentDialog());
        binding.btnShareSalaryReport.setOnClickListener(v -> {
            if (lastBreakdown != null) shareFullMonthReport();
        });
        binding.btnToggleCloseMonth.setOnClickListener(v -> toggleCloseMonth());
        binding.btnFormulaInfo.setOnClickListener(v -> showFormulaRulesDialog());

        binding.btnOpenSalaryHistory.setOnClickListener(v -> {
            SalaryHistoryFragment historyFragment = new SalaryHistoryFragment();
            historyFragment.show(getParentFragmentManager(), "salary_history");
        });

        refreshAllUi();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null && dao != null) {
            refreshAllUi();
        }
    }

    private void refreshAllUi() {
        updateReopenedMonthsBanner();
        runCalculation();
    }

    private void updateReopenedMonthsBanner() {
        if (binding == null) return;
        List<String> reopened = settingsManager.getReopenedClosedMonths();
        if (reopened.isEmpty()) {
            binding.cardReopenedMonthsNotice.setVisibility(View.GONE);
            return;
        }
        List<String> names = new ArrayList<String>();
        for (String ym : reopened) {
            try {
                names.add(formatMonthRu(YearMonth.parse(ym)));
            } catch (Exception e) {
                names.add(ym);
            }
        }
        binding.tvReopenedMonthsText.setText(
                "⚠️ Закрытые месяцы были открыты из-за изменения данных:\n" +
                        String.join(", ", names) +
                        "\nПроверьте расчёт и закройте их снова."
        );
        binding.cardReopenedMonthsNotice.setVisibility(View.VISIBLE);
    }
    private void updateCurrencyButtonLabel() {
        if (binding != null) {
            binding.btnPickSalaryCurrency.setText("Валюта ведомости: " + selectedCurrency + " ▼");
        }
    }

    private void showCurrencyPickerDialog() {
        final String[] currencies = {"BYN", "EUR", "USD", "RUB"};
        int checkedIdx = 0;
        for (int i = 0; i < currencies.length; i++) {
            if (currencies[i].equalsIgnoreCase(selectedCurrency)) {
                checkedIdx = i;
                break;
            }
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Валюта ведомости (пересчитает все открытые месяцы)")
                .setSingleChoiceItems(currencies, checkedIdx, (dialog, which) -> {
                    selectedCurrency = currencies[which];
                    settingsManager.setSelectedSalaryCurrency(selectedCurrency);
                    salaryService.convertAllOpenSalariesToCurrency(selectedCurrency);
                    updateCurrencyButtonLabel();
                    dialog.dismiss();
                    checkRatesFreshnessAndPrompt();
                    runCalculation();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void confirmRecalculateWithNewRules() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Пересчитать по текущим настройкам?")
                .setMessage("Старые правила расчёта за " + formatMonthRu(selectedMonth) +
                        " будут заменены на текущие из «Настроек».\n\nВернуть прежние ставки для этого месяца будет невозможно.")
                .setPositiveButton("Пересчитать", (d, w) -> {
                    salaryService.recalculateMonthWithCurrentSettings(selectedMonth.toString(), selectedCurrency);
                    runCalculation();
                    Toast.makeText(requireContext(), "Месяц пересчитан по текущим настройкам", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void toggleCloseMonth() {
        if (lastBreakdown == null) return;
        String ymStr = selectedMonth.toString();
        if (!currentMonthClosed) {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Закрыть месяц?")
                    .setMessage("Ведомость за " + formatMonthRu(selectedMonth) +
                            " будет отмечена как закрытая (расчёт завершён, остаток долга обнуляется).")
                    .setPositiveButton("Закрыть месяц", (d, w) -> {
                        currentMonthClosed = true;
                        settingsManager.clearReopenedMonth(ymStr);
                        saveCurrentBreakdownAndPayments();
                        updateReopenedMonthsBanner();
                        renderMonthPaymentsAndTotals();
                        Toast.makeText(requireContext(), "Месяц закрыт ✓", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        } else {
            currentMonthClosed = false;
            saveCurrentBreakdownAndPayments();
            renderMonthPaymentsAndTotals();
            Toast.makeText(requireContext(), "Месяц снова открыт", Toast.LENGTH_SHORT).show();
        }
    }
    private void checkRatesFreshnessAndPrompt() {
        if (binding == null) return;
        String lastLabel = settingsManager.getRatesLastUpdated();
        String lastIso = settingsManager.getRatesLastUpdatedIso();
        String todayIso = LocalDate.now().toString();

        boolean isManual = (lastLabel != null && lastLabel.startsWith("Вручную"));

        String msg;
        if (isManual) {
            msg = "Курсы выставлены вручную" + (lastIso != null && !lastIso.isEmpty() ? " (от " + lastIso + ")" : "");
        } else if (todayIso.equals(lastIso)) {
            return;
        } else if (lastIso == null || lastIso.isEmpty()) {
            msg = "Курсы валют не обновлялись (по умолчанию)";
        } else {
            try {
                long daysAgo = ChronoUnit.DAYS.between(LocalDate.parse(lastIso), LocalDate.now());
                msg = "Курсы от " + lastIso + " (прошло " + Math.max(1, daysAgo) + " дн.)";
            } catch (Exception e) {
                msg = "Проверьте актуальность курсов валют";
            }
        }

        Snackbar.make(binding.getRoot(), msg, Snackbar.LENGTH_LONG)
                .setAction("Обновить НБРБ", v -> {
                    Toast.makeText(requireContext(), "Загрузка курсов НБРБ...", Toast.LENGTH_SHORT).show();
                    CurrencyService.fetchNbrbRates(settingsManager, new CurrencyService.OnRatesUpdatedListener() {
                        @Override
                        public void onSuccess(double eur, double usd, double rubPer100) {
                            if (!isAdded()) return;
                            Toast.makeText(requireContext(), "Курсы НБРБ обновлены ✓", Toast.LENGTH_SHORT).show();
                            salaryService.convertAllOpenSalariesToCurrency(selectedCurrency);
                            if (binding != null) {
                                runCalculation();
                            }
                        }

                        @Override
                        public void onError(String message) {
                            if (!isAdded()) return;
                            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .show();
    }

    private void updateMonthLabel() {
        binding.btnPickSalaryMonth.setText(formatMonthRu(selectedMonth));
    }

    private String formatMonthRu(YearMonth ym) {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("LLLL yyyy", new Locale("ru"));
        String raw = ym.format(fmt);
        return raw.substring(0, 1).toUpperCase(Locale.getDefault()) + raw.substring(1);
    }

    private void showYearMonthDialog() {
        final String[] years = {"2026", "2027", "2028", "2029", "2030"};
        final String[] months = {
                "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
                "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
        };

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Выберите год")
                .setItems(years, (d, yearIdx) -> {
                    int year = Integer.parseInt(years[yearIdx]);
                    new MaterialAlertDialogBuilder(requireContext())
                            .setTitle("Выберите месяц (" + year + ")")
                            .setItems(months, (d2, monthIdx) -> {
                                selectedMonth = YearMonth.of(year, monthIdx + 1);
                                ignoreActiveTripForCurrentMonth = false;
                                updateMonthLabel();
                                runCalculation();
                            })
                            .show();
                })
                .show();
    }
    private void runCalculation() {
        try {
            String ymStr = selectedMonth.toString();
            Salary saved = dao.getSalaryByMonth(ymStr);

            if (saved != null && saved.currency != null && !saved.currency.isEmpty()) {
                selectedCurrency = saved.currency;
            } else {
                selectedCurrency = settingsManager.getSelectedSalaryCurrency();
            }
            updateCurrencyButtonLabel();

            lastBreakdown = salaryService.calculateForMonth(
                    ymStr,
                    selectedCurrency,
                    ignoreActiveTripForCurrentMonth,
                    null
            );

            binding.layoutActiveTripPlaceholder.setVisibility(View.GONE);
            binding.cardSalaryResult.setVisibility(View.VISIBLE);
            binding.tvPreliminaryCalcBanner.setVisibility(
                    ignoreActiveTripForCurrentMonth ? View.VISIBLE : View.GONE
            );

            if (saved != null) {
                currentMonthPayments = SalaryHistoryFragment.parsePayments(saved.paymentsJson);
                currentMonthClosed = saved.isClosed;
                boolean hasDifferentRules = settingsManager.isSnapshotDifferentFromCurrent(saved.rulesSnapshotJson);
                binding.btnRecalculateNewRules.setVisibility(hasDifferentRules ? View.VISIBLE : View.GONE);
            } else {
                currentMonthPayments = new ArrayList<SalaryHistoryFragment.PaymentRecord>();
                currentMonthClosed = false;
                binding.btnRecalculateNewRules.setVisibility(View.GONE);
            }

            binding.tvSalaryResultTitle.setText("Ведомость за " + formatMonthRu(selectedMonth) + " (рейсов: " + lastBreakdown.tripsCount + ")");
            renderBreakdownCells(lastBreakdown);

            if (lastBreakdown.tripReports.isEmpty()) {
                binding.btnOpenMonthTrips.setVisibility(View.GONE);
            } else {
                binding.btnOpenMonthTrips.setVisibility(View.VISIBLE);
                binding.btnOpenMonthTrips.setText("🚛 Расчёт по каждому рейсу (" + lastBreakdown.tripReports.size() + " шт.) →");
            }

            renderMonthPaymentsAndTotals();
        } catch (IllegalStateException ex) {
            lastBreakdown = null;
            binding.cardSalaryResult.setVisibility(View.GONE);
            binding.layoutActiveTripPlaceholder.setVisibility(View.VISIBLE);
            binding.tvActiveTripPlaceholderMsg.setText(ex.getMessage());
        }
    }

    private void renderBreakdownCells(SalaryService.SalaryBreakdown breakdown) {
        LinearLayout container = binding.layoutSalaryItemsContainer;
        container.removeAllViews();

        if (breakdown.items.isEmpty()) {
            TextView tvEmpty = new TextView(requireContext());
            tvEmpty.setText("За этот месяц нет начислений");
            tvEmpty.setTextColor(Color.parseColor("#757575"));
            container.addView(tvEmpty);
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        int padH = (int) (10 * density);
        int padV = (int) (8 * density);
        int marginB = (int) (6 * density);

        for (SalaryService.BreakdownItem item : breakdown.items) {
            LinearLayout cell = new LinearLayout(requireContext());
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            cell.setPadding(padH, padV, padH, padV);

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(8 * density);
            if (item.isDeduction) {
                bg.setColor(Color.parseColor("#FFEBEE"));
                bg.setStroke((int) density, Color.parseColor("#FFCDD2"));
            } else if (item.isBonus) {
                bg.setColor(Color.parseColor("#E8F5E9"));
                bg.setStroke((int) density, Color.parseColor("#C8E6C9"));
            } else {
                bg.setColor(Color.parseColor("#F5F7FA"));
                bg.setStroke((int) density, Color.parseColor("#E0E4E8"));
            }
            cell.setBackground(bg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = marginB;
            cell.setLayoutParams(lp);

            LinearLayout leftCol = new LinearLayout(requireContext());
            leftCol.setOrientation(LinearLayout.VERTICAL);
            leftCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvName = new TextView(requireContext());
            tvName.setText(item.title);
            tvName.setTextSize(14f);
            tvName.setTypeface(null, Typeface.BOLD);
            tvName.setTextColor(Color.parseColor("#212121"));

            TextView tvSub = new TextView(requireContext());
            tvSub.setText(item.subtitle);
            tvSub.setTextSize(12f);
            tvSub.setTextColor(Color.parseColor("#616161"));

            leftCol.addView(tvName);
            leftCol.addView(tvSub);

            TextView tvAmount = new TextView(requireContext());
            String sign = item.isDeduction ? "−" : "+";
            tvAmount.setText(String.format(Locale.US, "%s%.2f %s",
                    sign, item.amountKopecks / 100.0, breakdown.targetCurrency));
            tvAmount.setTextSize(15f);
            tvAmount.setTypeface(null, Typeface.BOLD);
            tvAmount.setTextColor(item.isDeduction ? Color.parseColor("#C62828") : Color.parseColor("#1B5E20"));

            cell.addView(leftCol);
            cell.addView(tvAmount);
            container.addView(cell);
        }
    }
    private void showAddMonthPaymentDialog() {
        if (lastBreakdown == null) return;

        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, 0);

        LinearLayout catRow = new LinearLayout(requireContext());
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        catRow.setGravity(Gravity.CENTER_VERTICAL);

        Spinner spCat = new Spinner(requireContext());
        spCat.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button btnAddCat = new Button(requireContext());
        btnAddCat.setText("+");
        btnAddCat.setMinimumWidth(0);
        btnAddCat.setMinWidth(0);

        Button btnRemoveCat = new Button(requireContext());
        btnRemoveCat.setText("−");
        btnRemoveCat.setTextColor(Color.parseColor("#C62828"));
        btnRemoveCat.setMinimumWidth(0);
        btnRemoveCat.setMinWidth(0);

        catRow.addView(spCat);
        catRow.addView(btnAddCat);
        catRow.addView(btnRemoveCat);
        layout.addView(catRow);

        setupPaymentCategorySpinner(spCat, btnAddCat, btnRemoveCat);

        String[] currencies = {"BYN", "EUR", "USD", "RUB"};
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);

        EditText etAmount = new EditText(requireContext());
        etAmount.setHint("Сумма");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etAmount.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Spinner spCurrency = new Spinner(requireContext());
        spCurrency.setAdapter(new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, currencies));
        for (int i = 0; i < currencies.length; i++) {
            if (currencies[i].equalsIgnoreCase(selectedCurrency)) {
                spCurrency.setSelection(i);
                break;
            }
        }

        row.addView(etAmount);
        row.addView(spCurrency);
        layout.addView(row);

        EditText etDate = new EditText(requireContext());
        etDate.setHint("Дата платежа");
        etDate.setText(LocalDate.now().toString());
        etDate.setFocusable(false);
        etDate.setOnClickListener(v -> {
            Calendar cal = Calendar.getInstance();
            new DatePickerDialog(requireContext(), (view, y, m, d) ->
                    etDate.setText(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)),
                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
        });
        layout.addView(etDate);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Новый платёж от бухгалтера")
                .setView(layout)
                .setPositiveButton("Добавить", (d, w) -> {
                    String raw = etAmount.getText().toString().trim().replace(',', '.');
                    if (raw.isEmpty()) return;
                    double val;
                    try {
                        val = Double.parseDouble(raw);
                    } catch (NumberFormatException e) {
                        Toast.makeText(requireContext(), "Некорректная сумма", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String payCur = currencies[spCurrency.getSelectedItemPosition()];
                    Object sel = spCat.getSelectedItem();
                    String note = (sel != null && !sel.toString().trim().isEmpty())
                            ? sel.toString().trim()
                            : "Платёж от бухгалтера";

                    currentMonthPayments.add(new SalaryHistoryFragment.PaymentRecord(
                            etDate.getText().toString(),
                            Math.round(val * 100),
                            payCur,
                            note
                    ));
                    saveCurrentBreakdownAndPayments();
                    renderMonthPaymentsAndTotals();
                    Toast.makeText(requireContext(), "Платёж записан", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void setupPaymentCategorySpinner(Spinner spinner, Button btnAdd, Button btnRemove) {
        List<String> items = new ArrayList<String>(settingsManager.getPaymentCategories());
        if (items.isEmpty()) {
            items.add("Платёж от бухгалтера");
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);

        btnAdd.setOnClickListener(v -> {
            EditText etNewCat = new EditText(requireContext());
            etNewCat.setHint("Название платежа (напр. Аванс)");
            LinearLayout box = new LinearLayout(requireContext());
            box.setPadding(48, 24, 48, 8);
            box.addView(etNewCat, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            new AlertDialog.Builder(requireContext())
                    .setTitle("Новый тип платежа")
                    .setView(box)
                    .setPositiveButton("Добавить", (d, w) -> {
                        String cat = etNewCat.getText().toString().trim();
                        if (cat.isEmpty()) return;
                        settingsManager.addPaymentCategory(cat);
                        items.clear();
                        items.addAll(settingsManager.getPaymentCategories());
                        adapter.notifyDataSetChanged();
                        int newIdx = items.indexOf(cat);
                        if (newIdx >= 0) spinner.setSelection(newIdx);
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        });

        btnRemove.setOnClickListener(v -> {
            List<String> currentCats = settingsManager.getPaymentCategories();
            if (currentCats.isEmpty()) {
                Toast.makeText(requireContext(), "Список пуст", Toast.LENGTH_SHORT).show();
                return;
            }
            String[] catArray = currentCats.toArray(new String[0]);
            new AlertDialog.Builder(requireContext())
                    .setTitle("Удалить тип платежа")
                    .setItems(catArray, (d, which) -> {
                        String toRemove = catArray[which];
                        settingsManager.removePaymentCategory(toRemove);
                        items.clear();
                        items.addAll(settingsManager.getPaymentCategories());
                        if (items.isEmpty()) items.add("Платёж от бухгалтера");
                        adapter.notifyDataSetChanged();
                        spinner.setSelection(0);
                        Toast.makeText(requireContext(), "Удалено: " + toRemove, Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        });
    }
    private void renderMonthPaymentsAndTotals() {
        if (lastBreakdown == null) return;

        LinearLayout container = binding.layoutMonthPaymentsContainer;
        container.removeAllViews();
        binding.tvNoMonthPayments.setVisibility(currentMonthPayments.isEmpty() ? View.VISIBLE : View.GONE);

        float density = getResources().getDisplayMetrics().density;
        int padH = (int) (10 * density);
        int padV = (int) (6 * density);
        int marginB = (int) (6 * density);

        long totalPaidInSelectedCur = 0L;
        for (int i = 0; i < currentMonthPayments.size(); i++) {
            final int idx = i;
            SalaryHistoryFragment.PaymentRecord p = currentMonthPayments.get(i);
            long converted = settingsManager.convertKopecks(p.amountKopecks, p.currency, selectedCurrency);
            totalPaidInSelectedCur += converted;

            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(padH, padV, padH, padV);

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(8 * density);
            bg.setColor(Color.parseColor("#E8F5E9"));
            bg.setStroke((int) density, Color.parseColor("#C8E6C9"));
            row.setBackground(bg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = marginB;
            row.setLayoutParams(lp);

            TextView tvPay = new TextView(requireContext());
            tvPay.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tvPay.setText(String.format(Locale.US, "%s (%s) — %.2f %s",
                    p.note, p.date, p.amountKopecks / 100.0, p.currency));
            tvPay.setTextSize(13.5f);
            tvPay.setTextColor(Color.parseColor("#1B5E20"));

            MaterialButton btnRemove = new MaterialButton(requireContext(), null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnRemove.setText("✕");
            btnRemove.setMinimumWidth(0);
            btnRemove.setMinWidth(0);
            btnRemove.setOnClickListener(v -> {
                currentMonthPayments.remove(idx);
                saveCurrentBreakdownAndPayments();
                renderMonthPaymentsAndTotals();
            });
            row.addView(tvPay);
            row.addView(btnRemove);
            container.addView(row);
        }

        long accrued = lastBreakdown.totalKopecks;
        long remaining = accrued - totalPaidInSelectedCur;
        binding.tvSalaryAccruedSub.setText(String.format(Locale.US,
                "Начислено за месяц: %.2f %s", accrued / 100.0, selectedCurrency));
        binding.tvSalaryPaidSub.setText(String.format(Locale.US,
                "Выплачено бухгалтером: −%.2f %s", totalPaidInSelectedCur / 100.0, selectedCurrency));

        if (currentMonthClosed) {
            binding.tvSalaryTotal.setText("МЕСЯЦ ЗАКРЫТ ✓");
            binding.tvSalaryTotal.setTextColor(Color.parseColor("#2E7D32"));
            binding.btnToggleCloseMonth.setText("Открыть месяц");
            binding.btnToggleCloseMonth.setTextColor(Color.parseColor("#1565C0"));
            binding.btnToggleCloseMonth.setStrokeColor(android.content.res.ColorStateList.valueOf(Color.parseColor("#1565C0")));
        } else {
            binding.tvSalaryTotal.setText(String.format(Locale.US,
                    "ИТОГО К ВЫПЛАТЕ: %.2f %s", remaining / 100.0, selectedCurrency));
            binding.tvSalaryTotal.setTextColor(Color.parseColor("#1565C0"));
            binding.btnToggleCloseMonth.setText("🔒 Закрыть месяц");
            binding.btnToggleCloseMonth.setTextColor(Color.parseColor("#2E7D32"));
            binding.btnToggleCloseMonth.setStrokeColor(android.content.res.ColorStateList.valueOf(Color.parseColor("#2E7D32")));
        }
    }

    private void saveCurrentBreakdownAndPayments() {
        if (lastBreakdown == null) return;
        salaryService.saveBreakdownToHistory(lastBreakdown);
        Salary saved = dao.getSalaryByMonth(lastBreakdown.monthKey);
        if (saved != null) {
            saved.paymentsJson = SalaryHistoryFragment.serializePayments(currentMonthPayments);
            saved.isClosed = currentMonthClosed;
            dao.saveSalary(saved);
        }
    }

    private void shareFullMonthReport() {
        String title = formatMonthRu(selectedMonth);
        String baseReport = SalaryService.buildShareableReportText(lastBreakdown, title);
        long totalPaid = 0L;
        for (SalaryHistoryFragment.PaymentRecord p : currentMonthPayments) {
            totalPaid += settingsManager.convertKopecks(p.amountKopecks, p.currency, selectedCurrency);
        }
        String fullText = SalaryService.buildFullMonthShareableReport(
                baseReport,
                selectedCurrency,
                lastBreakdown.totalKopecks,
                currentMonthPayments,
                totalPaid,
                currentMonthClosed
        );
        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/plain");
        sendIntent.putExtra(Intent.EXTRA_SUBJECT, "Отчёт по зарплате за " + title);
        sendIntent.putExtra(Intent.EXTRA_TEXT, fullText);
        startActivity(Intent.createChooser(sendIntent, "Отправить отчёт через..."));
    }
    private void showFormulaRulesDialog() {
        Salary saved = dao.getSalaryByMonth(selectedMonth.toString());
        SettingsManager.CalculationRulesSnapshot rules = (saved != null && saved.rulesSnapshotJson != null && !saved.rulesSnapshotJson.trim().isEmpty())
                ? settingsManager.parseRulesSnapshot(saved.rulesSnapshotJson)
                : settingsManager.getCurrentRulesSnapshot();

        StringBuilder sb = new StringBuilder();
        sb.append("Правила расчёта для ").append(formatMonthRu(selectedMonth)).append(":\n\n");
        if (rules.distanceEnabled && rules.tariffKmKopecks > 0) {
            sb.append(String.format(Locale.US, "• Пробег: %.2f %s за 1 км\n",
                    rules.tariffKmKopecks / 100.0, rules.tariffKmCurrency));
        } else {
            sb.append("• Пробег: отключено\n");
        }
        if (rules.idleEnabled && rules.idleRateKopecks > 0) {
            int freeIdle = rules.freeIdleDays;
            String idleStart = (freeIdle <= 0) ? "с 1-го дня" : ("с " + (freeIdle + 1) + "-го дня, беспл.: " + freeIdle);
            sb.append(String.format(Locale.US, "• Простой: %.2f %s / день (%s)\n",
                    rules.idleRateKopecks / 100.0, rules.idleRateCurrency, idleStart));
        } else {
            sb.append("• Простой: отключено\n");
        }
        List<SettingsManager.CountryRate> countries = rules.countryRates;
        if (!countries.isEmpty()) {
            sb.append("\n• Суточные по странам:\n");
            for (SettingsManager.CountryRate r : countries) {
                sb.append(String.format(Locale.US, "   — %s: %.2f %s / день\n",
                        r.country, r.dailyKopecks / 100.0, r.currency));
            }
        } else {
            sb.append("\n• Суточные по странам: не настроены\n");
        }
        List<SettingsManager.CustomFormulaRule> customRules = rules.customRules;
        boolean hasActiveRules = false;
        for (SettingsManager.CustomFormulaRule rule : customRules) {
            if (!rule.isEnabled || rule.value == 0) continue;
            if (!hasActiveRules) {
                sb.append("\n• Включённые пункты конструктора:\n");
                hasActiveRules = true;
            }
            String sign = rule.isAddition ? "+" : "−";
            if ("PERCENT".equals(rule.type)) {
                String baseDesc = resolvePercentBaseLabel(rule.percentBase, customRules);
                sb.append(String.format(Locale.US, "   — %s: %s%.2f%% (%s)\n",
                        rule.name, sign, rule.value, baseDesc));
            } else {
                String period = "PER_TRIP".equals(rule.type) ? "за каждый рейс" : "в месяц";
                sb.append(String.format(Locale.US, "   — %s: %s%.2f %s (%s)\n",
                        rule.name, sign, rule.value, rule.currency, period));
            }
        }
        sb.append("\n• Чеки и разовые операции:\n");
        sb.append("   — Обычные чеки и доплаты прибавляются (+), штрафы вычитаются (−)\n");
        sb.append("\nВсе суммы пересчитываются в валюту ведомости (").append(selectedCurrency).append(").");
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Правила расчёта")
                .setMessage(sb.toString())
                .setPositiveButton("Понятно", null)
                .show();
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

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}