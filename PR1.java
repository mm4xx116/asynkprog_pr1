import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Random;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

public class PR1 {

    // Магазин — керує запасом товару через Semaphore
    static class ProductStore {
        private final Semaphore stockSemaphore; // кожен дозвіл = 1 одиниця товару
        private final Object printLock = new Object(); // для акуратного виводу

        ProductStore(int initialStock) {
            this.stockSemaphore = new Semaphore(initialStock, true);
        }

        /**
         * Адміністратор додає count одиниць товару — це release() семафора.
         */
        void addStock(int count, String adminName) {
            if (count <= 0) return;
            stockSemaphore.release(count);
            safePrint(adminName + " додав(ла) " + count + " одиниць товару. (Тепер доступно ~" 
                      + stockSemaphore.availablePermits() + ")");
        }

        /**
         * Покупець намагається купити 1 одиницю.
         * Чекає до timeoutSeconds, якщо товару немає.
         *
         * Повертає true, якщо купив, false — якщо не вдалося.
         */
        boolean buy(String buyerName, long timeoutSeconds) {
            try {
                safePrint(buyerName + " намагається купити товар...");
                boolean got = stockSemaphore.tryAcquire(timeoutSeconds, TimeUnit.SECONDS);
                if (got) {
                    safePrint(buyerName + " успішно купив(ла) товар. (Залишилось ~" 
                              + stockSemaphore.availablePermits() + ")");
                    return true;
                } else {
                    safePrint(buyerName + ": На жаль, товар відсутній — спробував(ла) " 
                              + timeoutSeconds + " сек і не зміг(ла) придбати.");
                    return false;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                safePrint(buyerName + ": операція перервана.");
                return false;
            }
        }

        int available() {
            return stockSemaphore.availablePermits();
        }

        private void safePrint(String s) {
            synchronized (printLock) {
                System.out.printf("[%s] %s%n", LocalTime.now().format(DateTimeFormatter.ISO_LOCAL_TIME), s);
            }
        }
    }

    // Магазинні години — простий об'єкт, який повідомляє чи відкрито зараз
    static class ShopHours {
        private final LocalTime openTime;
        private final LocalTime closeTime;

        ShopHours(LocalTime openTime, LocalTime closeTime) {
            this.openTime = openTime;
            this.closeTime = closeTime;
        }

        // Для симуляції ми порівнюємо з реальним часом програми.
        boolean isOpen(LocalTime now) {
            // простий інтервал open <= now < close
            return !now.isBefore(openTime) && now.isBefore(closeTime);
        }

        String prettyHours() {
            DateTimeFormatter f = DateTimeFormatter.ofPattern("HH:mm");
            return openTime.format(f) + " — " + closeTime.format(f);
        }
    }

    // Адміністратор: додає товар періодично
    static class Admin implements Runnable {
        private final ProductStore store;
        private final ShopHours hours;
        private final String name;
        private final int addAmount;
        private final long intervalMillis;
        private volatile boolean running = true;

        Admin(String name, ProductStore store, ShopHours hours, int addAmount, long intervalMillis) {
            this.name = name;
            this.store = store;
            this.hours = hours;
            this.addAmount = addAmount;
            this.intervalMillis = intervalMillis;
        }

        public void stop() { running = false; }

        @Override
        public void run() {
            try {
                while (running) {
                    LocalTime now = LocalTime.now();
                    if (hours.isOpen(now)) {
                        store.addStock(addAmount, name);
                    } else {
                        store.safePrint(name + ": Магазин зачинений (" + hours.prettyHours() + "). Нічого не додаю.");
                    }
                    Thread.sleep(intervalMillis);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                store.safePrint(name + ": Прервано роботу адміністратора.");
            } catch (Exception ex) {
                store.safePrint(name + ": Помилка адміністратора: " + ex.getMessage());
            } finally {
                store.safePrint(name + " завершив роботу.");
            }
        }
    }

    // Покупець: приходить і намагається купити
    static class Buyer implements Runnable {
        private final ProductStore store;
        private final ShopHours hours;
        private final String name;
        private final long waitIfNoStockSeconds;

        Buyer(String name, ProductStore store, ShopHours hours, long waitIfNoStockSeconds) {
            this.name = name;
            this.store = store;
            this.hours = hours;
            this.waitIfNoStockSeconds = waitIfNoStockSeconds;
        }

        @Override
        public void run() {
            try {
                LocalTime now = LocalTime.now();
                if (!hours.isOpen(now)) {
                    store.safePrint(name + ": Магазин зараз зачинений (" + hours.prettyHours() + "). Приходжу пізніше.");
                    return;
                }
                boolean success = store.buy(name, waitIfNoStockSeconds);
                if (!success) {
                    // можна повідомити клієнту альтернативи
                    store.safePrint(name + ": Пропоную підписатися на повідомлення про надходження.");
                }
            } catch (Exception ex) {
                store.safePrint(name + ": Помилка під час купівлі: " + ex.getMessage());
            } finally {
                // показуємо стан потоку наприкінці
                store.safePrint(name + ": завершив(ла) операцію (стан потоку: " 
                                  + Thread.currentThread().getState() + ").");
            }
        }
    }

    // Головний метод: налаштування симуляції та запуск потоків
    public static void main(String[] args) throws InterruptedException {
        // Початкові параметри симуляції
        int initialStock = 2;           // початковий запас
        int adminAdds = 3;              // скільки товарів додає адміністратор за раз
        long adminIntervalMs = 7000;    // інтервал додавання (7 сек)
        long buyerWaitSeconds = 3;      // скільки покупець готовий чекати при відсутності товару
        long simulationDurationMs = 30000; // загальна тривалість симуляції (30 сек)

        // Налаштування робочих годин (зручніше: відкрито прямо зараз для демонстрації)
        LocalTime now = LocalTime.now();
        ShopHours hours = new ShopHours(now.minusMinutes(1), now.plusMinutes(10)); // відкрито зараз

        ProductStore store = new ProductStore(initialStock);

        // Створюємо адміністратора
        Admin adminRunnable = new Admin("Адміністратор", store, hours, adminAdds, adminIntervalMs);
        Thread adminThread = new Thread(adminRunnable, "Admin-Thread");

        // Запускаємо адміністратора
        adminThread.start();

        // Створюємо та запускаємо кілька покупців в різний час
        Random rnd = new Random();
        int buyerCount = 8;
        Thread[] buyers = new Thread[buyerCount];

        for (int i = 0; i < buyerCount; i++) {
            String buyerName = "Покупець-" + (i + 1);
            Buyer b = new Buyer(buyerName, store, hours, buyerWaitSeconds);
            Thread t = new Thread(b, "Buyer-Thread-" + (i + 1));
            buyers[i] = t;

            // Старт покупця з випадковою затримкою (щоб імітувати прихід клієнтів)
            int delayMs = 500 + rnd.nextInt(2500); // від 0.5 до 3 с
            Thread.sleep(delayMs);
            t.start();

            // Для демонстрації станів потоків: виведемо стан відразу після старту
            store.safePrint("Після старту потоку " + t.getName() + " — стан: " + t.getState());
        }

        // Запустимо окремий спостерігач — через короткі інтервали виводить стан адміна і доступний запас
        long observerIntervalMs = 5000;
        long elapsed = 0;
        while (elapsed < simulationDurationMs) {
            Thread.sleep(observerIntervalMs);
            elapsed += observerIntervalMs;
            store.safePrint("=== Спостерігач: зараз запас ~" + store.available() 
                            + " | Стан admin-потоку: " + adminThread.getState() + " ===");
        }

        // Завершуємо адміністратора
        adminRunnable.stop();
        adminThread.interrupt();
        adminThread.join(2000);

        // Чекаємо завершення покупців
        for (Thread bt : buyers) {
            if (bt != null) bt.join(1000);
        }

        store.safePrint("Симуляція завершена. Дякуємо, що завітали до нашого магазину.");
    }
}
