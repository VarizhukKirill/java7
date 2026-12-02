import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;


public class Lab7 {

    static final double V = 120;            // швидкість, пікселів за секунду
    static final int FISH_PER_KIND = 6;     // кількість рибок кожного виду

    //  Модель 
    static class Fish {
        double x, y;
        double dir = 1;                     // +1 або -1
        final Color color;
        Fish(double x, double y, Color color, double dir) {
            this.x = x; this.y = y; this.color = color; this.dir = dir;
        }
    }

    /** Спільна колекція рибок; усі звернення синхронізовані. */
    static class Aquarium {
        private final List<Fish> goldfish = new ArrayList<>();
        private final List<Fish> guppies = new ArrayList<>();
        private volatile int width = 800, height = 500;

        Aquarium() {
            Random r = new Random();
            for (int i = 0; i < FISH_PER_KIND; i++) {
                goldfish.add(new Fish(r.nextInt(width), 40 + r.nextInt(height - 80),
                        new Color(255, 170, 0), r.nextBoolean() ? 1 : -1));
                guppies.add(new Fish(40 + r.nextInt(width - 80), r.nextInt(height),
                        new Color(60, 140, 230), r.nextBoolean() ? 1 : -1));
            }
        }
        List<Fish> goldfish() { return goldfish; }
        List<Fish> guppies() { return guppies; }
        int getWidth() { return width; }
        int getHeight() { return height; }
        void setSize(int w, int h) { width = w; height = h; }
    }

    //  Потоки 
    abstract static class BaseAI extends Thread {
        protected final Aquarium aquarium;
        protected final List<Fish> fishes;
        private boolean paused = false;     // захищено монітором this
        private volatile boolean running = true;
        private final Runnable repaint;

        BaseAI(String name, Aquarium aquarium, List<Fish> fishes, Runnable repaint) {
            super(name);
            this.aquarium = aquarium;
            this.fishes = fishes;
            this.repaint = repaint;
            setDaemon(true);
        }

        /** Алгоритм руху однієї рибки за dt секунд. */
        protected abstract void move(Fish f, double dt);

        public synchronized void pauseAI() { paused = true; }

        public synchronized void resumeAI() {
            paused = false;
            notifyAll();
        }

        public void stopAI() {
            running = false;
            resumeAI();
        }

        private synchronized void waitIfPaused() throws InterruptedException {
            while (paused && running) wait();
        }

        @Override
        public void run() {
            long last = System.nanoTime();
            try {
                while (running) {
                    waitIfPaused();
                    long now = System.nanoTime();
                    double dt = (now - last) / 1e9;
                    last = now;
                    synchronized (fishes) {
                        for (Fish f : fishes) move(f, dt);
                    }
                    SwingUtilities.invokeLater(repaint);   // малювання тільки в EDT
                    Thread.sleep(16);
                    if (paused) last = System.nanoTime();  // не стрибати після паузи
                }
            } catch (InterruptedException ignored) {
            }
        }
    }

    /** Золоті рибки: рух уздовж осі X з розворотом на краях. */
    static class GoldfishAI extends BaseAI {
        GoldfishAI(Aquarium a, Runnable repaint) {
            super("Goldfish", a, a.goldfish(), repaint);
        }
        @Override
        protected void move(Fish f, double dt) {
            f.x += f.dir * V * dt;
            int w = aquarium.getWidth();
            if (f.x < 0) { f.x = 0; f.dir = 1; }
            else if (f.x > w) { f.x = w; f.dir = -1; }
        }
    }

    /** Гупі: рух уздовж осі Y з розворотом на краях. */
    static class GuppyAI extends BaseAI {
        GuppyAI(Aquarium a, Runnable repaint) {
            super("Guppy", a, a.guppies(), repaint);
        }
        @Override
        protected void move(Fish f, double dt) {
            f.y += f.dir * V * dt;
            int h = aquarium.getHeight();
            if (f.y < 0) { f.y = 0; f.dir = 1; }
            else if (f.y > h) { f.y = h; f.dir = -1; }
        }
    }

    //  Відображення 
    static class AquariumPanel extends JPanel {
        private final Aquarium aquarium;
        AquariumPanel(Aquarium aquarium) {
            this.aquarium = aquarium;
            setBackground(new Color(200, 235, 255));
            setPreferredSize(new Dimension(aquarium.getWidth(), aquarium.getHeight()));
        }
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            aquarium.setSize(getWidth(), getHeight());
            draw(g, aquarium.goldfish());
            draw(g, aquarium.guppies());
        }
        private void draw(Graphics g, List<Fish> list) {
            synchronized (list) {
                for (Fish f : list) {
                    g.setColor(f.color);
                    g.fillOval((int) f.x - 12, (int) f.y - 7, 24, 14);
                    int tx = (int) f.x - (int) (f.dir * 12);
                    int[] xs = {(int) f.x, tx - (int) (f.dir * 8), tx - (int) (f.dir * 8)};
                    int[] ys = {(int) f.y, (int) f.y - 7, (int) f.y + 7};
                    g.fillPolygon(xs, ys, 3);
                }
            }
        }
    }

    //  Панель керування 
    static JPanel controls(String title, BaseAI ai) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        p.add(new JLabel(title));
        JButton pause = new JButton("Пауза");
        JButton resume = new JButton("Продовжити");
        pause.addActionListener(e -> ai.pauseAI());
        resume.addActionListener(e -> ai.resumeAI());
        JComboBox<String> prio = new JComboBox<>(new String[]{"MIN_PRIORITY", "NORM_PRIORITY", "MAX_PRIORITY"});
        prio.setSelectedIndex(1);
        prio.addActionListener(e -> ai.setPriority(switch (prio.getSelectedIndex()) {
            case 0 -> Thread.MIN_PRIORITY;
            case 2 -> Thread.MAX_PRIORITY;
            default -> Thread.NORM_PRIORITY;
        }));
        p.add(pause);
        p.add(resume);
        p.add(new JLabel("Пріоритет:"));
        p.add(prio);
        return p;
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            Aquarium aquarium = new Aquarium();
            AquariumPanel panel = new AquariumPanel(aquarium);
            Runnable repaint = panel::repaint;

            GoldfishAI goldfishAI = new GoldfishAI(aquarium, repaint);
            GuppyAI guppyAI = new GuppyAI(aquarium, repaint);

            JPanel bottom = new JPanel(new GridLayout(2, 1));
            bottom.add(controls("Золоті рибки (X):", goldfishAI));
            bottom.add(controls("Гупі (Y):", guppyAI));

            JFrame frame = new JFrame("Лабораторна робота №7 — Акваріум (варіант 3)");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.add(panel, BorderLayout.CENTER);
            frame.add(bottom, BorderLayout.SOUTH);
            frame.pack();
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);

            goldfishAI.start();
            guppyAI.start();
        });
    }
}
