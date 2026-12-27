package by.kovalevskiy.driversalary.ui;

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
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import by.kovalevskiy.driversalary.data.dao.AppDao;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.data.entity.Salary;
import by.kovalevskiy.driversalary.databinding.FragmentSalaryHistoryBinding;
import by.kovalevskiy.driversalary.service.SalaryService;
import by.kovalevskiy.driversalary.service.SettingsManager;
import by.kovalevskiy.driversalary.R;

public class SalaryHistoryFragment extends DialogFragment {

    public static class PaymentRecord {
        public String date;
        public long amountKopecks;
        public String currency;
        public String note;

        public PaymentRecord(String date, long amountKopecks, String currency, String note) {
            this.date = date;
            this.amountKopecks = amountKopecks;
            this.currency = currency;
            this.note = note;
        }
    }

    private FragmentSalaryHistoryBinding binding;
    private AppDao dao;
    private SettingsManager settingsManager;
    private SalaryService salaryService;

    private List<Salary> filteredSalaries = new ArrayList<>();
    private String selectedYearFilter = String.valueOf(YearMonth.now().getYear()); // "ALL" или "2026"

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(DialogFragment.STYLE_NORMAL, R.style.Theme_DriverSalary);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSalaryHistoryBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        dao = AppDatabase.getInstance(requireContext()).appDao();
        settingsManager = new SettingsManager(requireContext());
        salaryService = new SalaryService(dao, settingsManager);

        GradientDrawable summaryBg = new GradientDrawable();
        summaryBg.setCornerRadius(12 * getResources().getDisplayMetrics().density);
        summaryBg.setColor(Color.parseColor("#E3F2FD"));
        summaryBg.setStroke((int) getResources().getDisplayMetrics().density, Color.parseColor("#90CAF9"));
        binding.cardYearlySummary.setBackground(summaryBg);

        binding.btnHistoryBack.setOnClickListener(v -> dismiss());
        binding.btnHistoryYearFilter.setOnClickListener(v -> showYearFilterDialog());

        reloadList();
    }

    private void showYearFilterDialog() {
        int startYear = 2026;
        int endYear = Math.max(YearMonth.now().getYear(), startYear) + 1;

        List<String> options = new ArrayList<>();
        options.add("За всё время");
        for (int y = startYear; y <= endYear; y++) {
            options.add(y + " год");
        }

        String[] items = options.toArray(new String[0]);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Выберите период")
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        selectedYearFilter = "ALL";
                    } else {
                        selectedYearFilter = String.valueOf(startYear + which - 1);
                    }
                    reloadList();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void reloadList() {
        List<Salary> all = dao.getAllSalaries();
        filteredSalaries = new ArrayList<>();

        if ("ALL".equals(selectedYearFilter)) {
            binding.btnHistoryYearFilter.setText("Период: За всё время ▼");
            filteredSalaries.addAll(all);
        } else {
            binding.btnHistoryYearFilter.setText("Период: " + selectedYearFilter + " год ▼");
            for (Salary s : all) {
                if (s.month != null && s.month.startsWith(selectedYearFilter)) {
                    filteredSalaries.add(s);
                }
            }
        }

        if (filteredSalaries.isEmpty()) {
            binding.tvHistoryEmpty.setVisibility(View.VISIBLE);
            binding.listSalaryHistory.setVisibility(View.GONE);
            binding.cardYearlySummary.setVisibility(View.GONE);
            return;
        }

        binding.tvHistoryEmpty.setVisibility(View.GONE);
        binding.listSalaryHistory.setVisibility(View.VISIBLE);
        binding.cardYearlySummary.setVisibility(View.VISIBLE);

        // Сводка в выбранной валюте ведомости
        String displayCur = settingsManager.getSelectedSalaryCurrency();
        long sumAccrued = 0L;
        long sumPaid = 0L;
        int sumTrips = 0;
        int sumDistance = 0;

        for (Salary s : filteredSalaries) {
            String sCur = (s.currency == null || s.currency.isEmpty()) ? "BYN" : s.currency;
            sumAccrued += settingsManager.convertKopecks(s.totalAmount, sCur, displayCur);
            long paidInSCur = calculateTotalPaidInTargetCurrency(s);
            sumPaid += settingsManager.convertKopecks(paidInSCur, sCur, displayCur);
            sumTrips += s.tripsCount;
            sumDistance += s.totalDistance;
        }

        long sumRemaining = sumAccrued - sumPaid;
        String periodTitle = "ALL".equals(selectedYearFilter) ? "за всё время" : ("за " + selectedYearFilter + " год");

        binding.tvYearlyTotal.setText(String.format(Locale.US,
                "Начислено %s: %.2f %s", periodTitle, sumAccrued / 100.0, displayCur));
        binding.tvYearlyStats.setText(String.format(Locale.US,
                "Выплачено: %.2f %s | Остаток: %.2f %s\nРейсов: %d | Пробег: %d км",
                sumPaid / 100.0, displayCur, sumRemaining / 100.0, displayCur, sumTrips, sumDistance));

        binding.listSalaryHistory.setAdapter(new SalaryCardsAdapter());
    }

    private class SalaryCardsAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return filteredSalaries.size();
        }

        @Override
        public Salary getItem(int position) {
            return filteredSalaries.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            float density = getResources().getDisplayMetrics().density;
            int pad = (int) (14 * density);

            LinearLayout card = new LinearLayout(requireContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(pad, pad, pad, pad);

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(12 * density);
            bg.setColor(Color.WHITE);
            bg.setStroke((int) density, Color.parseColor("#E0E0E0"));
            card.setBackground(bg);

            Salary s = getItem(position);
            String cur = (s.currency == null || s.currency.isEmpty()) ? "BYN" : s.currency;
            long paidInSalaryCur = calculateTotalPaidInTargetCurrency(s);
            long remaining = s.totalAmount - paidInSalaryCur;

            LinearLayout headerRow = new LinearLayout(requireContext());
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvMonth = new TextView(requireContext());
            tvMonth.setText(formatMonthTitle(s.month));
            tvMonth.setTextSize(17f);
            tvMonth.setTypeface(null, Typeface.BOLD);
            tvMonth.setTextColor(Color.parseColor("#1565C0"));
            tvMonth.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvStatus = new TextView(requireContext());
            if (s.isClosed) {
                tvStatus.setText("ЗАКРЫТ ✓");
                tvStatus.setTextColor(Color.parseColor("#2E7D32"));
            } else if (remaining <= 0 && s.totalAmount > 0) {
                tvStatus.setText("ВЫПЛАЧЕНО");
                tvStatus.setTextColor(Color.parseColor("#2E7D32"));
            } else {
                tvStatus.setText("ОТКРЫТ");
                tvStatus.setTextColor(Color.parseColor("#EF6C00"));
            }
            tvStatus.setTextSize(12f);
            tvStatus.setTypeface(null, Typeface.BOLD);
            tvStatus.setPadding(0, 0, (int) (8 * density), 0);

            MaterialButton btnDel = new MaterialButton(requireContext(), null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnDel.setText("✕");
            btnDel.setTextColor(Color.parseColor("#C62828"));
            btnDel.setMinimumWidth(0);
            btnDel.setMinWidth(0);
            btnDel.setOnClickListener(v -> confirmDeleteSalary(s));
            headerRow.addView(tvMonth);
            headerRow.addView(tvStatus);
            headerRow.addView(btnDel);
            card.addView(headerRow);
            TextView tvAmounts = new TextView(requireContext());
            tvAmounts.setText(String.format(Locale.US,
                    "Начислено: %.2f %s\nВыплачено бухгалтером: %.2f %s\nОстаток долга: %.2f %s",
                    s.totalAmount / 100.0, cur,
                    paidInSalaryCur / 100.0, cur,
                    remaining / 100.0, cur));
            tvAmounts.setTextSize(14f);
            tvAmounts.setTextColor(Color.parseColor("#212121"));
            tvAmounts.setPadding(0, (int) (6 * density), 0, (int) (10 * density));
            card.addView(tvAmounts);
            LinearLayout btnsRow = new LinearLayout(requireContext());
            btnsRow.setOrientation(LinearLayout.HORIZONTAL);
            MaterialButton btnAddPay = new MaterialButton(requireContext(), null,
                    com.google.android.material.R.attr.materialButtonTonalStyle);
            btnAddPay.setText("+ Выплата");
            btnAddPay.setEnabled(!s.isClosed);
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp1.rightMargin = (int) (6 * density);
            btnAddPay.setLayoutParams(lp1);
            btnAddPay.setOnClickListener(v -> showAddPaymentDialog(s));
            MaterialButton btnDetails = new MaterialButton(requireContext(), null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnDetails.setText("Детали и отчёт");
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp2.leftMargin = (int) (6 * density);
            btnDetails.setLayoutParams(lp2);
            btnDetails.setOnClickListener(v -> showSalaryActionsDialog(s));
            btnsRow.addView(btnAddPay);
            btnsRow.addView(btnDetails);
            card.addView(btnsRow);
            card.setOnClickListener(v -> showSalaryActionsDialog(s));
            return card;
        }
    }
    private String formatMonthTitle(String ymStr) {
        try {
            YearMonth ym = YearMonth.parse(ymStr);
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("LLLL yyyy", new Locale("ru"));
            String raw = ym.format(fmt);
            return raw.substring(0, 1).toUpperCase(Locale.getDefault()) + raw.substring(1);
        } catch (Exception e) {
            return ymStr;
        }
    }
    private void showSalaryActionsDialog(Salary s) {
        String cur = (s.currency == null || s.currency.isEmpty()) ? "BYN" : s.currency;
        List<PaymentRecord> payments = parsePayments(s.paymentsJson);
        long paidInSalaryCur = calculateTotalPaidInTargetCurrency(s);
        long remaining = s.totalAmount - paidInSalaryCur;

        StringBuilder info = new StringBuilder();
        info.append("Статус: ").append(s.isClosed ? "Закрыт (архив)" : "Открыт").append("\n");
        info.append(String.format(Locale.US, "Начислено: %.2f %s\n", s.totalAmount / 100.0, cur));
        info.append(String.format(Locale.US, "Выплачено: %.2f %s\n", paidInSalaryCur / 100.0, cur));
        info.append(String.format(Locale.US, "Остаток долга: %.2f %s\n", remaining / 100.0, cur));

        if (!payments.isEmpty()) {
            info.append("\nИстория выплат от бухгалтера:\n");
            for (PaymentRecord p : payments) {
                info.append(String.format(Locale.US, "• %s: %.2f %s (%s)\n",
                        p.date, p.amountKopecks / 100.0, p.currency, p.note));
            }
        }

        if (s.detailsText != null && !s.detailsText.isEmpty()) {
            info.append("\nДетализация расчёта:\n").append(s.detailsText);
        }

        String[] actions = s.isClosed
                ? new String[]{
                "📤 Отправить отчёт (Viber / Telegram)",
                "Переоткрыть месяц",
                "🗑 Удалить ведомость"
        }
                : new String[]{
                "📤 Отправить отчёт (Viber / Telegram)",
                "Внести выплату от бухгалтера",
                "Удалить последнюю выплату",
                "Закрыть месяц",
                "🗑 Удалить ведомость"
        };

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Ведомость: " + formatMonthTitle(s.month))
                .setMessage(info.toString())
                .setItems(actions, (d, which) -> {
                    String chosen = actions[which];
                    if (chosen.contains("Отправить отчёт")) {
                        shareHistorySalaryReport(s, payments, paidInSalaryCur, remaining);
                    } else if ("Переоткрыть месяц".equals(chosen)) {
                        s.isClosed = false;
                        dao.saveSalary(s);
                        reloadList();
                    } else if ("Внести выплату от бухгалтера".equals(chosen)) {
                        showAddPaymentDialog(s);
                    } else if ("Удалить последнюю выплату".equals(chosen)) {
                        if (!payments.isEmpty()) {
                            payments.remove(payments.size() - 1);
                            s.paymentsJson = serializePayments(payments);
                            dao.saveSalary(s);
                            reloadList();
                            Toast.makeText(requireContext(), "Последняя выплата удалена", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(requireContext(), "Выплат ещё не было", Toast.LENGTH_SHORT).show();
                        }
                    } else if ("Закрыть месяц".equals(chosen)) {
                        s.isClosed = true;
                        dao.saveSalary(s);
                        reloadList();
                        Toast.makeText(requireContext(), "Месяц закрыт", Toast.LENGTH_SHORT).show();
                    } else if (chosen.contains("Удалить ведомость")) {
                        confirmDeleteSalary(s);
                    }
                })
                .setNegativeButton("Закрыть окно", null)
                .show();
    }

    private void confirmDeleteSalary(Salary s) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Удаление ведомости")
                .setMessage("Вы действительно хотите удалить ведомость за " + formatMonthTitle(s.month) + " из истории?")
                .setPositiveButton("Да, удалить", (d, w) -> {
                    dao.deleteSalary(s);
                    reloadList();
                    Toast.makeText(requireContext(), "Ведомость удалена", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void shareHistorySalaryReport(Salary s, List<PaymentRecord> payments, long paidKopecks, long remainingKopecks) {
        String cur = (s.currency == null || s.currency.isEmpty()) ? "BYN" : s.currency;
        String title = formatMonthTitle(s.month);

        String reportText;
        try {
            SalaryService.SalaryBreakdown fresh = salaryService.calculateForMonth(s.month, cur);
            reportText = SalaryService.buildShareableReportText(fresh, title);
        } catch (Exception e) {
            reportText = "📊 ОТЧЁТ ПО ЗАРПЛАТЕ: " + title + "\n" +
                    (s.detailsText != null ? s.detailsText : "") + "\n" +
                    String.format(Locale.US, "💰 ИТОГО: %.2f %s\n", s.totalAmount / 100.0, cur);
        }

        StringBuilder full = new StringBuilder(reportText);
        full.append("\n--------------------------------\n");
        full.append(String.format(Locale.US, "Выплачено бухгалтером: %.2f %s\n", paidKopecks / 100.0, cur));
        full.append(String.format(Locale.US, "Остаток к выплате: %.2f %s\n", remainingKopecks / 100.0, cur));
        if (!payments.isEmpty()) {
            full.append("Выплаты:\n");
            for (PaymentRecord p : payments) {
                full.append(String.format(Locale.US, "• %s: %.2f %s (%s)\n",
                        p.date, p.amountKopecks / 100.0, p.currency, p.note));
            }
        }

        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/plain");
        sendIntent.putExtra(Intent.EXTRA_SUBJECT, "Отчёт по зарплате за " + title);
        sendIntent.putExtra(Intent.EXTRA_TEXT, full.toString());
        startActivity(Intent.createChooser(sendIntent, "Отправить отчёт через..."));
    }

    private void showAddPaymentDialog(Salary s) {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, 0);

        String[] currencies = {"BYN", "EUR", "USD", "RUB"};
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);

        EditText etAmount = new EditText(requireContext());
        etAmount.setHint("Сумма выплаты");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etAmount.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Spinner spCurrency = new Spinner(requireContext());
        spCurrency.setAdapter(new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, currencies));
        for (int i = 0; i < currencies.length; i++) {
            if (currencies[i].equalsIgnoreCase(s.currency)) {
                spCurrency.setSelection(i);
                break;
            }
        }

        row.addView(etAmount);
        row.addView(spCurrency);
        layout.addView(row);

        EditText etDate = new EditText(requireContext());
        etDate.setHint("Дата выплаты");
        etDate.setText(LocalDate.now().toString());
        etDate.setFocusable(false);
        etDate.setOnClickListener(v -> {
            Calendar cal = Calendar.getInstance();
            new DatePickerDialog(requireContext(), (view, y, m, d) ->
                    etDate.setText(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)),
                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
        });
        layout.addView(etDate);

        EditText etNote = new EditText(requireContext());
        etNote.setHint("Комментарий (например: аванс на карту, расчёт)");
        layout.addView(etNote);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Новая выплата за " + formatMonthTitle(s.month))
                .setView(layout)
                .setPositiveButton("Сохранить", (d, w) -> {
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
                    String note = etNote.getText().toString().trim();
                    if (note.isEmpty()) note = "Выплата";

                    List<PaymentRecord> list = parsePayments(s.paymentsJson);
                    list.add(new PaymentRecord(etDate.getText().toString(), Math.round(val * 100), payCur, note));
                    s.paymentsJson = serializePayments(list);
                    dao.saveSalary(s);
                    reloadList();
                    Toast.makeText(requireContext(), "Выплата учтена", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private long calculateTotalPaidInTargetCurrency(Salary s) {
        String targetCur = (s.currency == null || s.currency.isEmpty()) ? "BYN" : s.currency;
        long total = 0L;
        for (PaymentRecord p : parsePayments(s.paymentsJson)) {
            total += settingsManager.convertKopecks(p.amountKopecks, p.currency, targetCur);
        }
        return total;
    }
    public static List<PaymentRecord> parsePayments(String json) {
        List<PaymentRecord> list = new ArrayList<>();
        if (json == null || json.isEmpty()) return list;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                list.add(new PaymentRecord(
                        o.optString("date", ""),
                        o.optLong("amountKopecks", 0L),
                        o.optString("currency", "BYN"),
                        o.optString("note", "Выплата")
                ));
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public static String serializePayments(List<PaymentRecord> list) {
        JSONArray arr = new JSONArray();
        for (PaymentRecord p : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("date", p.date);
                o.put("amountKopecks", p.amountKopecks);
                o.put("currency", p.currency);
                o.put("note", p.note);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        return arr.toString();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
