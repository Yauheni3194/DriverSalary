package by.kovalevskiy.driversalary;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import by.kovalevskiy.driversalary.databinding.ActivityMainBinding;
import by.kovalevskiy.driversalary.service.LicenseManager;
import by.kovalevskiy.driversalary.ui.ReceiptsFragment;
import by.kovalevskiy.driversalary.ui.SalaryFragment;
import by.kovalevskiy.driversalary.ui.SettingsFragment;
import by.kovalevskiy.driversalary.ui.TripsFragment;

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;
    private LicenseManager licenseManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        licenseManager = new LicenseManager(this);

        if (!licenseManager.hasAccess()) {
            showActivationDialog(false, this::initApp);
        } else {
            initApp();
        }
    }

    private void initApp() {
        binding.viewPager.setAdapter(new FragmentStateAdapter(this) {
            @NonNull
            @Override
            public Fragment createFragment(int position) {
                switch (position) {
                    case 0:
                        return new TripsFragment();
                    case 1:
                        return new ReceiptsFragment();
                    case 2:
                        return new SalaryFragment();
                    case 3:
                        return new SettingsFragment();
                    default:
                        return new TripsFragment();
                }
            }

            @Override
            public int getItemCount() {
                return 4;
            }
        });

        // Держим соседние вкладки в памяти для мгновенного свайпа без мерцания
        binding.viewPager.setOffscreenPageLimit(3);

        // Синхронизация свайпа с нижней панелью
        binding.viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                switch (position) {
                    case 0:
                        binding.bottomNavigation.setSelectedItemId(R.id.nav_trips);
                        break;
                    case 1:
                        binding.bottomNavigation.setSelectedItemId(R.id.nav_receipts);
                        break;
                    case 2:
                        binding.bottomNavigation.setSelectedItemId(R.id.nav_salary);
                        break;
                    case 3:
                        binding.bottomNavigation.setSelectedItemId(R.id.nav_settings);
                        break;
                }
            }
        });

        // Синхронизация нажатий на нижнюю панель со свайп-контейнером
        binding.bottomNavigation.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_trips) {
                binding.viewPager.setCurrentItem(0, true);
                return true;
            } else if (id == R.id.nav_receipts) {
                binding.viewPager.setCurrentItem(1, true);
                return true;
            } else if (id == R.id.nav_salary) {
                binding.viewPager.setCurrentItem(2, true);
                return true;
            } else if (id == R.id.nav_settings) {
                binding.viewPager.setCurrentItem(3, true);
                return true;
            }
            return false;
        });

        getSupportFragmentManager().setFragmentResultListener(
                "switch_tab_to_trips",
                this,
                (requestKey, result) -> {
                    if (binding != null) {
                        binding.viewPager.setCurrentItem(0, true);
                    }
                }
        );

        autoUpdateNbrbRatesIfNeeded();
    }

    private void autoUpdateNbrbRatesIfNeeded() {
        by.kovalevskiy.driversalary.service.SettingsManager settings =
                new by.kovalevskiy.driversalary.service.SettingsManager(this);
        if (!settings.isAutoUpdateRatesEnabled()) {
            return;
        }
        String lastLabel = settings.getRatesLastUpdated();
        if (lastLabel != null && lastLabel.startsWith("Вручную")) {
            return;
        }
        String todayIso = java.time.LocalDate.now().toString();
        String lastIso = settings.getRatesLastUpdatedIso();
        if (todayIso.equals(lastIso)) {
            return;
        }

        by.kovalevskiy.driversalary.service.CurrencyService.fetchNbrbRates(
                settings,
                new by.kovalevskiy.driversalary.service.CurrencyService.OnRatesUpdatedListener() {
                    @Override
                    public void onSuccess(double eur, double usd, double rubPer100) {
                        if (isFinishing() || isDestroyed()) return;
                        by.kovalevskiy.driversalary.data.db.AppDatabase db =
                                by.kovalevskiy.driversalary.data.db.AppDatabase.getInstance(MainActivity.this);
                        by.kovalevskiy.driversalary.service.SalaryService salaryService =
                                new by.kovalevskiy.driversalary.service.SalaryService(db.appDao(), settings);
                        salaryService.syncCurrentAndFutureOpenSalariesWithNewSettings();
                    }

                    @Override
                    public void onError(String message) {
                        // Тихо игнорируем при отсутствии интернета
                    }
                }
        );
    }

    public void showActivationDialog(boolean isVoluntary, @Nullable Runnable onActivatedSuccess) {
        String deviceCode = licenseManager.getDeviceCode();

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(60, 40, 60, 20);

        TextView tvInfo = new TextView(this);
        if (isVoluntary) {
            tvInfo.setText("Отправьте этот код разработчику, чтобы получить пароль для полной версии:");
        } else {
            tvInfo.setText("Пробный период (45 дней) завершён.\n\nДля продолжения работы отправьте этот код разработчику и введите полученный пароль:");
        }
        tvInfo.setTextSize(15f);
        layout.addView(tvInfo);

        TextView tvCode = new TextView(this);
        tvCode.setText(deviceCode);
        tvCode.setTextSize(30f);
        tvCode.setTypeface(null, Typeface.BOLD);
        tvCode.setTextColor(0xFF1565C0);
        tvCode.setGravity(Gravity.CENTER);
        tvCode.setPadding(0, 24, 0, 12);
        layout.addView(tvCode);

        Button btnCopy = new Button(this);
        btnCopy.setText("Скопировать код");
        btnCopy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Device Code", deviceCode));
            Toast.makeText(this, "Код " + deviceCode + " скопирован", Toast.LENGTH_SHORT).show();
        });
        layout.addView(btnCopy);

        Button btnContact = new Button(this);
        btnContact.setText("💬 Связаться с разработчиком");
        btnContact.setOnClickListener(v -> showContactDeveloperDialog());
        layout.addView(btnContact);

        EditText etPassword = new EditText(this);
        etPassword.setHint("Введите 6-значный пароль");
        etPassword.setInputType(InputType.TYPE_CLASS_NUMBER);
        etPassword.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        etPassword.setGravity(Gravity.CENTER);
        etPassword.setTextSize(20f);
        layout.addView(etPassword);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle("Активация приложения")
                .setView(layout)
                .setCancelable(isVoluntary)
                .setPositiveButton("Активировать", null);

        if (isVoluntary) {
            builder.setNegativeButton("Закрыть", null);
        }

        AlertDialog dialog = builder.create();

        dialog.setOnShowListener(d -> {
            Button btnActivate = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            btnActivate.setOnClickListener(v -> {
                String entered = etPassword.getText().toString();
                if (licenseManager.tryActivate(entered)) {
                    Toast.makeText(this, "Полная версия активирована!", Toast.LENGTH_LONG).show();
                    dialog.dismiss();
                    if (onActivatedSuccess != null) {
                        onActivatedSuccess.run();
                    }
                } else {
                    etPassword.setError("Неверный пароль");
                }
            });
        });

        dialog.show();
    }

    public void showContactDeveloperDialog() {
        final String PHONE_CLEAN = "+375333777021";
        final String PHONE_DISPLAY = "+375 (33) 377-70-21";
        final String EMAIL = "kovalevskiy.zhenya@gmail.com";

        String[] options = {
                "📞 " + PHONE_DISPLAY + " (нажмите, чтобы скопировать)",
                "✉️ " + EMAIL + " (нажмите, чтобы скопировать)"
        };

        new AlertDialog.Builder(this)
                .setTitle("Связь с разработчиком")
                .setItems(options, (dialog, which) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (which == 0) {
                        cm.setPrimaryClip(ClipData.newPlainText("Phone", PHONE_CLEAN));
                        Toast.makeText(this, "Номер " + PHONE_DISPLAY + " скопирован", Toast.LENGTH_SHORT).show();
                    } else if (which == 1) {
                        cm.setPrimaryClip(ClipData.newPlainText("Email", EMAIL));
                        Toast.makeText(this, "Почта " + EMAIL + " скопирована", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }
}
