package by.kovalevskiy.driversalary.ui;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import by.kovalevskiy.driversalary.R;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.data.entity.Salary;
import by.kovalevskiy.driversalary.databinding.FragmentSalaryHistoryBinding;

public class SalaryHistoryFragment extends Fragment {

    private FragmentSalaryHistoryBinding binding;
    private AppDatabase db;
    private List<Salary> filteredSalaries = new ArrayList<>();

    // -1 = За всё время, иначе конкретный год
    private int selectedYear = YearMonth.now().getYear();
    private boolean isFirstLoad = true;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentSalaryHistoryBinding.inflate(inflater, container, false);
        db = AppDatabase.getInstance(requireContext());

        GradientDrawable summaryBg = new GradientDrawable();
        summaryBg.setCornerRadius(16f);
        summaryBg.setColor(Color.parseColor("#E3F2FD"));
        summaryBg.setStroke(2, Color.parseColor("#64B5F6"));
        binding.cardYearlySummary.setBackground(summaryBg);

        binding.btnHistoryBack.setOnClickListener(v ->
                requireActivity().getSupportFragmentManager().popBackStack()
        );

        binding.btnHistoryYearFilter.setOnClickListener(v -> showYearFilterDialog());

        loadHistory();

        binding.listSalaryHistory.setOnItemClickListener((parent, view, position, id) -> {
            Salary s = filteredSalaries.get(position);
            showSalaryDetailsDialog(s);
        });

        return binding.getRoot();
    }

    private void showYearFilterDialog() {
        List<Salary> all = db.appDao().getAllSalaries();
        if (all.isEmpty()) {
            Toast.makeText(requireContext(), "Сохранённых расчётов пока нет", Toast.LENGTH_SHORT).show();
            return;
        }

        // Собираем только те годы, за которые реально есть записи в базе (они уже отсортированы от новых к старым)
        Set<Integer> availableYearsSet = new LinkedHashSet<>();
        for (Salary s : all) {
            if (s.month != null && s.month.length() >= 4) {
                try {
                    availableYearsSet.add(Integer.parseInt(s.month.substring(0, 4)));
                } catch (NumberFormatException ignored) {
                }
            }
        }

        List<Integer> availableYears = new ArrayList<>(availableYearsSet);
        List<String> options = new ArrayList<>();
        options.add("За всё время");
        for (Integer year : availableYears) {
            options.add(year + " год");
        }

        new AlertDialog.Builder(requireContext())
                .setTitle("Показать итоги за период")
                .setItems(options.toArray(new String[0]), (d, which) -> {
                    if (which == 0) {
                        selectedYear = -1;
                    } else {
                        selectedYear = availableYears.get(which - 1);
                    }
                    loadHistory();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void loadHistory() {
        List<Salary> all = db.appDao().getAllSalaries();

        if (all.isEmpty()) {
            binding.btnHistoryYearFilter.setVisibility(View.GONE);
            binding.cardYearlySummary.setVisibility(View.GONE);
            binding.tvHistoryEmpty.setVisibility(View.VISIBLE);
            binding.listSalaryHistory.setVisibility(View.GONE);
            return;
        }

        binding.btnHistoryYearFilter.setVisibility(View.VISIBLE);

        // При первом открытии: если за текущий год записей нет, автоматически выбираем последний доступный год
        if (isFirstLoad) {
            isFirstLoad = false;
            boolean hasCurrentYear = false;
            String currentPrefix = String.valueOf(selectedYear);
            for (Salary s : all) {
                if (s.month != null && s.month.startsWith(currentPrefix)) {
                    hasCurrentYear = true;
                    break;
                }
            }
            if (!hasCurrentYear && all.get(0).month != null && all.get(0).month.length() >= 4) {
                try {
                    selectedYear = Integer.parseInt(all.get(0).month.substring(0, 4));
                } catch (NumberFormatException ignored) {
                }
            }
        }

        filteredSalaries.clear();

        if (selectedYear == -1) {
            binding.btnHistoryYearFilter.setText("Период: За всё время ▼");
            filteredSalaries.addAll(all);
        } else {
            binding.btnHistoryYearFilter.setText("Период: " + selectedYear + " год ▼");
            String prefix = String.valueOf(selectedYear);
            for (Salary s : all) {
                if (s.month != null && s.month.startsWith(prefix)) {
                    filteredSalaries.add(s);
                }
            }
        }

        if (filteredSalaries.isEmpty()) {
            binding.cardYearlySummary.setVisibility(View.GONE);
            binding.tvHistoryEmpty.setVisibility(View.VISIBLE);
            binding.listSalaryHistory.setVisibility(View.GONE);
        } else {
            binding.cardYearlySummary.setVisibility(View.VISIBLE);
            binding.tvHistoryEmpty.setVisibility(View.GONE);
            binding.listSalaryHistory.setVisibility(View.VISIBLE);

            long sumKopecks = 0;
            int sumDistance = 0;
            int sumTrips = 0;
            long sumTotalDays = 0;

            for (Salary s : filteredSalaries) {
                sumKopecks += s.totalAmount;
                sumDistance += s.totalDistance;
                sumTrips += s.tripsCount;
                sumTotalDays += (s.totalBelarusDays + s.totalRussiaDays);
            }

            String periodLabel = (selectedYear == -1) ? "за всё время" : ("за " + selectedYear + " год");
            binding.tvYearlyTotal.setText(String.format(Locale.getDefault(),
                    "Итого %s: %.2f руб.", periodLabel, sumKopecks / 100.0));
            binding.tvYearlyStats.setText(String.format(Locale.getDefault(),
                    "Пробег: %d км | Рейсов: %d | Дней в рейсах: %d дн.",
                    sumDistance, sumTrips, sumTotalDays));

            binding.listSalaryHistory.setAdapter(new HistoryAdapter());
        }
    }

    private String formatMonthTitle(String yearMonthStr) {
        try {
            YearMonth ym = YearMonth.parse(yearMonthStr);
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("LLLL yyyy", new Locale("ru"));
            String title = ym.format(fmt);
            return title.substring(0, 1).toUpperCase() + title.substring(1);
        } catch (Exception e) {
            return yearMonthStr;
        }
    }

    private void showSalaryDetailsDialog(Salary s) {
        String title = formatMonthTitle(s.month);
        long totalDays = s.totalBelarusDays + s.totalRussiaDays;
        String message = String.format(Locale.getDefault(),
                "Итого к выплате: %.2f руб.\n\n" +
                        "Завершённых рейсов: %d (всего %d дн.)\n" +
                        "• Пробег (%d км): %.2f руб.\n" +
                        "• Суточные РБ (%d дн.): %.2f руб.\n" +
                        "• Суточные РФ (%d дн.): %.2f руб.\n" +
                        "• Простой с 3-го дня (%d опл. дн.): %.2f руб.\n" +
                        "• Компенсация по чекам: %.2f руб.",
                s.totalAmount / 100.0,
                s.tripsCount, totalDays,
                s.totalDistance, s.distancePayKopecks / 100.0,
                s.totalBelarusDays, s.belarusPayKopecks / 100.0,
                s.totalRussiaDays, s.russiaPayKopecks / 100.0,
                s.paidIdleDays, s.idlePayKopecks / 100.0,
                s.receiptsPayKopecks / 100.0
        );

        new AlertDialog.Builder(requireContext())
                .setTitle("Ведомость: " + title)
                .setMessage(message)
                .setPositiveButton("Закрыть", null)
                .setNegativeButton("Отправить", (d, w) -> {
                    String report = "Ведомость: " + title + "\n\n" + message;
                    android.content.Intent sendIntent = new android.content.Intent(android.content.Intent.ACTION_SEND);
                    sendIntent.setType("text/plain");
                    sendIntent.putExtra(android.content.Intent.EXTRA_TEXT, report);
                    startActivity(android.content.Intent.createChooser(sendIntent, "Отправить ведомость через"));
                })
                .setNeutralButton("Удалить из истории", (d, w) -> {
                    db.appDao().deleteSalary(s);
                    isFirstLoad = true;
                    loadHistory();
                    Toast.makeText(requireContext(), "Запись удалена", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private class HistoryAdapter extends BaseAdapter {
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
            if (convertView == null) {
                convertView = LayoutInflater.from(requireContext()).inflate(R.layout.item_receipt, parent, false);
            }

            Salary s = getItem(position);
            View root = convertView.findViewById(R.id.item_receipt_root);
            TextView tvTitle = convertView.findViewById(R.id.tv_receipt_title);
            TextView tvAmount = convertView.findViewById(R.id.tv_receipt_amount);
            TextView tvDate = convertView.findViewById(R.id.tv_receipt_date);
            TextView tvBadge = convertView.findViewById(R.id.tv_receipt_trip_badge);
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setCornerRadius(16f);
            cardBg.setColor(Color.parseColor("#F5F5F5"));
            cardBg.setStroke(2, Color.parseColor("#E0E0E0"));
            root.setBackground(cardBg);
            GradientDrawable amountBg = new GradientDrawable();
            amountBg.setCornerRadius(10f);
            amountBg.setColor(Color.parseColor("#E8F5E9"));
            tvAmount.setBackground(amountBg);
            tvAmount.setTextColor(Color.parseColor("#2E7D32"));
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(10f);
            badgeBg.setColor(Color.parseColor("#E3F2FD"));
            tvBadge.setBackground(badgeBg);
            tvBadge.setTextColor(Color.parseColor("#1565C0"));
            long totalDays = s.totalBelarusDays + s.totalRussiaDays;
            tvTitle.setText(formatMonthTitle(s.month));
            tvAmount.setText(String.format(Locale.getDefault(), "%.2f руб.", s.totalAmount / 100.0));
            tvDate.setText(String.format(Locale.getDefault(), "Пробег: %d км | Дней в рейсах: %d дн.",
                    s.totalDistance, totalDays));
            tvBadge.setText(String.format(Locale.getDefault(), "Рейсов: %d", s.tripsCount));
            return convertView;
        }
    }
}