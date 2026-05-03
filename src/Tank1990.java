import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import javax.swing.Timer;

public class Tank1990 extends JFrame {
    public StartScreen startScreen;
    private GamePanel gamePanel;

    public Tank1990() {
        setTitle("Tank 1990");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(433,458);
        setLocationRelativeTo(null);
        startScreen = new StartScreen(this);
        add(startScreen);
        setVisible(true);
    }

    public void startGame(boolean twoPlayerMode) {
        remove(startScreen);
        gamePanel = new GamePanel(this, twoPlayerMode);
        add(gamePanel);
        gamePanel.requestFocusInWindow();
        gamePanel.startGame();
        revalidate();
        repaint();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Tank1990());
    }
}

class StartScreen extends JPanel implements KeyListener {
    private int selectedOption;
    private Tank1990 frame;

    public StartScreen(Tank1990 frame) {
        this.frame = frame;
        selectedOption = 0;
        setFocusable(true);
        addKeyListener(this);
        requestFocusInWindow();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, getWidth(), getHeight());
        g.setFont(new Font("Arial", Font.BOLD, 30));
        g.setColor(selectedOption == 0 ? Color.YELLOW : Color.WHITE);
        g.drawString("1 Player", 180, 200); 
        g.setColor(selectedOption == 1 ? Color.YELLOW : Color.WHITE);
        g.drawString("2 Player", 180, 250);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Arial", Font.PLAIN, 20));
        g.drawString("Use UP/DOWN to select, ENTER to start", 100, 350);
    }

    @Override
    public void keyPressed(KeyEvent e) {
        int key = e.getKeyCode();
        if (key == KeyEvent.VK_UP) {
            selectedOption = Math.max(0, selectedOption - 1);
            repaint();
        } else if (key == KeyEvent.VK_DOWN) {
            selectedOption = Math.min(1, selectedOption + 1);
            repaint();
        } else if (key == KeyEvent.VK_ENTER) {
            frame.startGame(selectedOption == 1);
        }
    }

    @Override
    public void keyTyped(KeyEvent e) {}

    @Override
    public void keyReleased(KeyEvent e) {}
}

class GamePanel extends JPanel implements ActionListener, KeyListener {
    public final int TILE_SIZE = 32;
    public final int MAP_SIZE = 13;
    public final int DELAY = 30;
    public Timer timer;
    public Tank player1, player2;
    public CopyOnWriteArrayList<Tank> enemies;
    public CopyOnWriteArrayList<Bullet> bullets;
    public ArrayList<PowerUp> powerUps;
    public ArrayList<Explosion> explosions;
    public Map map;
    public boolean twoPlayerMode;
    public int enemyCount, totalEnemies, score;
    public int[] tankKills;
    public int round;
    public Random random;
    public Thread gameThread;
    public boolean gamePaused, enemiesFrozen, gameOver;
    public long freezeEndTime, shovelEndTime;
    public Tank1990 mainFrame;
    public boolean[] spawnPointsOccupied = new boolean[3];
    public final int[][] ENEMY_SPAWN_COORDS = {
        {0 * 32, 0 * 32}, {6 * 32, 0 * 32}, {12 * 32, 0 * 32}
    };
    private final int[][] initialMap = {
        {0, 0, 0, 2, 0, 0, 0, 2, 0, 0, 0, 0, 0},
        {3, 1, 0, 2, 0, 0, 0, 1, 0, 1, 0, 1, 0},
        {3, 1, 0, 3, 3, 3, 0, 1, 0, 1, 2, 1, 0},
        {3, 0, 0, 1, 0, 0, 1, 1, 0, 2, 0, 0, 5},
        {3, 0, 0, 1, 0, 1, 2, 0, 0, 1, 3, 1, 2},
        {3, 3, 0, 0, 0, 1, 0, 0, 2, 1, 3, 5, 0},
        {0, 1, 5, 1, 0, 3, 3, 2, 1, 0, 3, 1, 0},
        {0, 0, 0, 2, 3, 1, 0, 1, 0, 1, 0, 1, 0},
        {2, 1, 4, 2, 0, 1, 0, 1, 0, 4, 4, 1, 4},
        {4, 1, 2, 1, 0, 1, 1, 1, 0, 1, 2, 1, 4},
        {3, 1, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 4},
        {4, 1, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1, 4},
        {4, 1, 3, 1, 0, 1, 6, 1, 0, 1, 1, 1, 0}
    };
    private GameSaveManager saveManager;

    public GamePanel(Tank1990 frame, boolean twoPlayerMode) {
        this.mainFrame = frame;
        this.twoPlayerMode = twoPlayerMode;
        this.saveManager = new GameSaveManager();
        setFocusable(true);
        addKeyListener(this);
        timer = new Timer(DELAY, this);
        map = new Map(initialMap, this);
        player1 = new Tank(4 * TILE_SIZE, 11 * TILE_SIZE, 0, "PLAYER1", 3, this);
        player1.setFireCooldown(10);
        player2 = twoPlayerMode ? new Tank(8 * TILE_SIZE, 11 * TILE_SIZE, 0, "PLAYER2", 3, this) : null;
        if (player2 != null) player2.setFireCooldown(10);
        enemies = new CopyOnWriteArrayList<>();
        bullets = new CopyOnWriteArrayList<>();
        powerUps = new ArrayList<>();
        explosions = new ArrayList<>();
        enemyCount = 0;
        totalEnemies = 20;
        score = 0;
        tankKills = new int[4];
        round = 1;
        random = new Random();
        gamePaused = false;
        enemiesFrozen = false;
        gameOver = false;
        spawnInitialEnemies();
    }

    private void spawnInitialEnemies() {
        for (int i = 0; i < 3 && enemyCount < totalEnemies; i++) {
            int x = ENEMY_SPAWN_COORDS[i][0];
            int y = ENEMY_SPAWN_COORDS[i][1];
            int tileX = x / TILE_SIZE;
            int tileY = y / TILE_SIZE;
            if (map.getMap()[tileY][tileX] == 0 && !isSpawnPointOccupied(x, y)) {
                int type = random.nextInt(4);
                boolean isRed = (enemyCount == 3 || enemyCount == 10 || enemyCount == 17) || (random.nextDouble() < 0.3);
                Tank enemy = new Tank(x, y, 2, type, isRed, this);
                enemies.add(enemy);
                new Thread(new EnemyTankRunnable(enemy, this)).start();
                System.out.println("Düşman tankı spawnlandı: " + enemy.getPlayerType() + " Thread ID: " + Thread.currentThread().getId());
                enemyCount++;
                spawnPointsOccupied[i] = true;
            }
        }
    }

    public void startGame() {
        if (gameThread == null || !gameThread.isAlive()) {
            gameThread = new Thread(() -> {
                while (!gameOver) {
                    if (!gamePaused) {
                        gameUpdate();
                    }
                    try {
                        Thread.sleep(DELAY);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            });
            gameThread.start();
            System.out.println("Oyun thread’i başladı: Thread ID: " + gameThread.getId());
            new Thread(new PlayerTankRunnable(player1, this)).start();
            System.out.println("Oyuncu 1 thread’i başladı: Thread ID: " + Thread.currentThread().getId());
            if (twoPlayerMode && player2 != null) {
                new Thread(new PlayerTankRunnable(player2, this)).start();
                System.out.println("Oyuncu 2 thread’i başladı: Thread ID: " + Thread.currentThread().getId());
            }
            timer.start();
            requestFocusInWindow();
        }
    }

    private void gameUpdate() {
        ArrayList<Bullet> bulletsToRemove = new ArrayList<>();
        ArrayList<Tank> enemiesToRemove = new ArrayList<>();
        for (Bullet bullet : bullets) {
            if (bullet.checkCollision(map, player1, player2, enemies, powerUps, this, enemiesToRemove)) {
                bulletsToRemove.add(bullet);
            }
        }
        bullets.removeAll(bulletsToRemove);
        enemies.removeAll(enemiesToRemove);
        updateSpawnPoints();

        ArrayList<Explosion> explosionsToRemove = new ArrayList<>();
        for (Explosion explosion : new ArrayList<>(explosions)) {
            if (System.currentTimeMillis() > explosion.getEndTime()) {
                explosionsToRemove.add(explosion);
            }
        }
        explosions.removeAll(explosionsToRemove);

        if (enemies.isEmpty() && enemyCount >= totalEnemies) {
            round++;
            map.generateRandomMap();
            enemyCount = 0;
            spawnPointsOccupied = new boolean[3];
            respawnPlayer(player1);
            if (twoPlayerMode && player2 != null && player2.getHealth() <= 0) {
                player2 = new Tank(8 * TILE_SIZE, 11 * TILE_SIZE, 0, "PLAYER2", 3, this);
                new Thread(new PlayerTankRunnable(player2, this)).start();
                System.out.println("Oyuncu 2 yeniden spawnlandı: Thread ID: " + Thread.currentThread().getId());
            } else if (twoPlayerMode) {
                respawnPlayer(player2);
            }
            spawnInitialEnemies();
        }

        if (System.currentTimeMillis() > freezeEndTime) {
            enemiesFrozen = false;
        }
        if (System.currentTimeMillis() > shovelEndTime) {
            map.unshieldBase();
        }

        if (random.nextDouble() < 0.1) {
            spawnEnemy();
        }

        repaint();
    }

    private void spawnEnemy() {
        if (enemyCount >= totalEnemies || enemies.size() >= 4) return;
        int spawnIndex = random.nextInt(3);
        int x = ENEMY_SPAWN_COORDS[spawnIndex][0];
        int y = ENEMY_SPAWN_COORDS[spawnIndex][1];
        int tileX = x / TILE_SIZE;
        int tileY = y / TILE_SIZE;
        if (map.getMap()[tileY][tileX] == 0 && !isSpawnPointOccupied(x, y)) {
            int type = random.nextInt(4);
            boolean isRed = (enemyCount == 3 || enemyCount == 10 || enemyCount == 17) || (random.nextDouble() < 0.3);
            Tank enemy = new Tank(x, y, 2, type, isRed, this);
            synchronized (enemies) {
                enemies.add(enemy);
            }
            new Thread(new EnemyTankRunnable(enemy, this)).start();
            System.out.println("Düşman tankı spawnlandı: " + enemy.getPlayerType() + " Thread ID: " + Thread.currentThread().getId());
            enemyCount++;
            spawnPointsOccupied[spawnIndex] = true;
        }
    }

    private boolean isSpawnPointOccupied(int x, int y) {
        for (Tank enemy : enemies) {
            if (Math.abs(enemy.getX() - x) < TILE_SIZE && Math.abs(enemy.getY() - y) < TILE_SIZE) {
                return true;
            }
        }
        return false;
    }

    private void updateSpawnPoints() {
        for (int i = 0; i < 3; i++) {
            int x = ENEMY_SPAWN_COORDS[i][0];
            int y = ENEMY_SPAWN_COORDS[i][1];
            if (!isSpawnPointOccupied(x, y)) {
                spawnPointsOccupied[i] = false;
            }
        }
    }

    public CopyOnWriteArrayList<Bullet> getBullets() {
        return bullets;
    }

    public ArrayList<PowerUp> getPowerUps() {
        return powerUps;
    }

    public void addExplosion(int x, int y) {
        synchronized (explosions) {
            explosions.add(new Explosion(x, y));
        }
    }

    public void freezeEnemies() {
        enemiesFrozen = true;
        freezeEndTime = System.currentTimeMillis() + 10000;
    }

    public void shieldBase() {
        map.shieldBase();
        shovelEndTime = System.currentTimeMillis() + 10000;
    }

    public void gameOver() {
        gameOver = true;
        gamePaused = true;
        if (gameThread != null) {
            gameThread.interrupt();
        }
        for (Tank enemy : enemies) {
            enemy.stop();
        }
        player1.stop();
        if (player2 != null) player2.stop();
        timer.stop();
        repaint();
    }

    public boolean isGameOver() {
        return gameOver || (twoPlayerMode && player1.getHealth() <= 0 && (player2 == null || player2.getHealth() <= 0));
    }

    public boolean isPaused() {
        return gamePaused;
    }

    public boolean isEnemiesFrozen() {
        return enemiesFrozen;
    }

    public Tank getPlayer1() {
        return player1;
    }

    public Tank getPlayer2() {
        return player2;
    }

    public Map getMap() {
        return map;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, getWidth(), getHeight());
        map.draw(g);
        for (Tank enemy : enemies) {
            enemy.draw(g, map);
        }
        player1.draw(g, map);
        if (twoPlayerMode && player2 != null) {
            player2.draw(g, map);
        }
        for (Bullet bullet : bullets) {
            bullet.draw(g);
        }
        synchronized (powerUps) {
            for (PowerUp powerUp : powerUps) {
                powerUp.draw(g);
            }
        }
        synchronized (explosions) {
            for (Explosion explosion : explosions) {
                explosion.draw(g);
            }
        }
        g.setColor(Color.WHITE);
        g.setFont(new Font("Arial", Font.PLAIN, 20));
        g.drawString("Score: " + score, 10, 20);
        g.drawString("Round: " + round, 10, 40);
        g.drawString("P1 Lives: " + (player1.getHealth() > 0 ? player1.getHealth() : 0), 10, 60);
        if (twoPlayerMode) g.drawString("P2 Lives: " + (player2 != null ? player2.getHealth() : 0), 10, 80);
        if (gamePaused && !gameOver) {
            g.setColor(Color.RED);
            g.setFont(new Font("Arial", Font.BOLD, 30));
            g.drawString("Paused", 190, 240); 
        }
        if (gameOver) {
            g.setColor(Color.RED);
            g.setFont(new Font("Arial", Font.BOLD, 40));
            g.drawString(map.getMap()[12][6] == 6 ? "Game Over" : "Enemies Win!", 150, 240); 
            g.setFont(new Font("Arial", Font.PLAIN, 20));
            g.setColor(Color.WHITE);
            g.drawString("Basic Tanks Destroyed: " + tankKills[0] + " (+" + (tankKills[0] * 100) + ")", 130, 280);
            g.drawString("Fast Tanks Destroyed: " + tankKills[1] + " (+" + (tankKills[1] * 200) + ")", 130, 300);
            g.drawString("Power Tanks Destroyed: " + tankKills[2] + " (+" + (tankKills[2] * 300) + ")", 130, 320);
            g.drawString("Armor Tanks Destroyed: " + tankKills[3] + " (+" + (tankKills[3] * 400) + ")", 130, 340);
            g.drawString("Total Score: " + score, 130, 360);
            g.drawString("Press ENTER to return to menu", 130, 380);
        }
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        repaint();
    }

    @Override
    public void keyPressed(KeyEvent e) {
        int key = e.getKeyCode();
        if (key == KeyEvent.VK_P) {
            gamePaused = !gamePaused;
            if (gamePaused) {
                saveManager.saveGame(this);
            }
        }
        if (key == KeyEvent.VK_L) {
            saveManager.loadGame(this);
        }
        if (gameOver && key == KeyEvent.VK_ENTER) {
            mainFrame.remove(this);
            mainFrame.startScreen = new StartScreen(mainFrame);
            mainFrame.add(mainFrame.startScreen);
            mainFrame.revalidate();
            mainFrame.repaint();
            mainFrame.startScreen.requestFocusInWindow();
            return;
        }
        if (!gamePaused && !gameOver) {
            if (key == KeyEvent.VK_UP) player1.setDirection(0);
            else if (key == KeyEvent.VK_RIGHT) player1.setDirection(1);
            else if (key == KeyEvent.VK_DOWN) player1.setDirection(2);
            else if (key == KeyEvent.VK_LEFT) player1.setDirection(3);
            else if (key == KeyEvent.VK_Z || key == KeyEvent.VK_X) {
                Bullet bullet = player1.shoot();
                if (bullet != null) {
                    bullets.add(bullet);
                    System.out.println("Oyuncu 1 ateş etti: Bullet at (" + bullet.getX() + ", " + bullet.getY() + ")");
                } else {
                    System.out.println("Oyuncu 1 ateş edemedi: fireCooldown=" + player1.getFireCooldown());
                }
            }
            if (twoPlayerMode && player2 != null) {
                if (key == KeyEvent.VK_W) player2.setDirection(0);
                else if (key == KeyEvent.VK_D) player2.setDirection(1);
                else if (key == KeyEvent.VK_S) player2.setDirection(2);
                else if (key == KeyEvent.VK_A) player2.setDirection(3);
                else if (key == KeyEvent.VK_SPACE) {
                    Bullet bullet = player2.shoot();
                    if (bullet != null) {
                        bullets.add(bullet);
                        System.out.println("Oyuncu 2 ateş etti: Bullet at (" + bullet.getX() + ", " + bullet.getY() + ")");
                    } else {
                        System.out.println("Oyuncu 2 ateş edemedi: fireCooldown=" + player2.getFireCooldown());
                    }
                }
            }
        }
    }

    @Override
    public void keyReleased(KeyEvent e) {
        int key = e.getKeyCode();
        if (!gamePaused && !gameOver) {
            if (key == KeyEvent.VK_UP || key == KeyEvent.VK_RIGHT || key == KeyEvent.VK_DOWN || key == KeyEvent.VK_LEFT) {
                player1.stopMoving();
            }
            if (twoPlayerMode && player2 != null) {
                if (key == KeyEvent.VK_W || key == KeyEvent.VK_D || key == KeyEvent.VK_S || key == KeyEvent.VK_A) {
                    player2.stopMoving();
                }
            }
        }
    }

    @Override
    public void keyTyped(KeyEvent e) {}

    public void addScore(int points, int tankType) {
        score += points;
        tankKills[tankType]++;
    }

    public void respawnPlayer(Tank player) {
        if (player.getPlayerType().equals("PLAYER1")) {
            player1 = new Tank(4 * TILE_SIZE, 11 * TILE_SIZE, 0, "PLAYER1", player.getHealth() > 0 ? player.getHealth() : 3, this);
            player1.setFireCooldown(10);
            new Thread(new PlayerTankRunnable(player1, this)).start();
            System.out.println("Oyuncu 1 yeniden spawnlandı: Thread ID: " + Thread.currentThread().getId());
        } else if (player.getPlayerType().equals("PLAYER2")) {
            player2 = new Tank(8 * TILE_SIZE, 11 * TILE_SIZE, 0, "PLAYER2", player.getHealth() > 0 ? player.getHealth() : 3, this);
            player2.setFireCooldown(10);
            new Thread(new PlayerTankRunnable(player2, this)).start();
            System.out.println("Oyuncu 2 yeniden spawnlandı: Thread ID: " + Thread.currentThread().getId());
        }
    }

    public void destroyAllEnemies() {
        ArrayList<Tank> enemiesToRemove = new ArrayList<>();
        for (Tank enemy : enemies) {
            enemy.stop();
            addExplosion(enemy.getX(), enemy.getY());
            int points = enemy.getType() == 0 ? 100 : enemy.getType() == 1 ? 200 : enemy.getType() == 2 ? 300 : 400;
            addScore(points, enemy.getType());
            enemiesToRemove.add(enemy);
            if (enemy.isRed()) {
                int px, py, tileX, tileY;
                do {
                    px = random.nextInt(416) + 16;
                    py = random.nextInt(416) + 16;
                    tileX = px / 32;
                    tileY = py / 32;
                } while (tileX < 0 || tileX >= 13 || tileY < 0 || tileY >= 13 || map.getMap()[tileY][tileX] != 0);
                synchronized (powerUps) {
                    powerUps.add(new PowerUp(px, py, random.nextInt(6)));
                }
            }
        }
        enemies.removeAll(enemiesToRemove);
        updateSpawnPoints();
    }
}

class PlayerTankRunnable implements Runnable {
    private Tank tank;
    private GamePanel gamePanel;

    public PlayerTankRunnable(Tank tank, GamePanel gamePanel) {
        this.tank = tank;
        this.gamePanel = gamePanel;
    }

    @Override
    public void run() {
        System.out.println(tank.getPlayerType() + " thread’i başladı: Thread ID: " + Thread.currentThread().getId());
        while (tank.isRunning() && !gamePanel.isGameOver()) {
            if (!gamePanel.isPaused()) {
                tank.update(gamePanel.getMap(), gamePanel.getBullets());
                synchronized (gamePanel.getPowerUps()) {
                    for (PowerUp powerUp : new ArrayList<>(gamePanel.getPowerUps())) {
                        if (tank.checkPowerUpCollision(powerUp)) {
                            tank.applyPowerUp(powerUp, gamePanel);
                            gamePanel.getPowerUps().remove(powerUp);
                        }
                    }
                }
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        System.out.println(tank.getPlayerType() + " thread’i durduruldu: Thread ID: " + Thread.currentThread().getId());
    }
}

class EnemyTankRunnable implements Runnable {
    private Tank tank;
    private GamePanel gamePanel;

    public EnemyTankRunnable(Tank tank, GamePanel gamePanel) {
        this.tank = tank;
        this.gamePanel = gamePanel;
    }

    @Override
    public void run() {
        System.out.println(tank.getPlayerType() + " thread’i başladı: Thread ID: " + Thread.currentThread().getId());
        while (tank.isRunning() && !gamePanel.isGameOver()) {
            if (!gamePanel.isPaused() && !gamePanel.isEnemiesFrozen()) {
                tank.update(gamePanel.getMap(), gamePanel.getBullets());
                tank.move(gamePanel.getMap(), new Random(), gamePanel.getPlayer1(), gamePanel.getPlayer2());
                Bullet bullet = tank.checkAndShoot(gamePanel.getPlayer1(), gamePanel.getPlayer2(), gamePanel.getMap());
                if (bullet != null) {
                    synchronized (gamePanel.getBullets()) {
                        gamePanel.getBullets().add(bullet);
                        System.out.println(tank.getPlayerType() + " ateş etti: Bullet at (" + bullet.getX() + ", " + bullet.getY() + ")");
                    }
                }
                synchronized (gamePanel.getPowerUps()) {
                    for (PowerUp powerUp : new ArrayList<>(gamePanel.getPowerUps())) {
                        if (tank.checkPowerUpCollision(powerUp)) {
                            tank.applyPowerUp(powerUp, gamePanel);
                            gamePanel.getPowerUps().remove(powerUp);
                        }
                    }
                }
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        System.out.println(tank.getPlayerType() + " thread’i durduruldu: Thread ID: " + Thread.currentThread().getId());
    }
}

class GameSaveManager {
    public void saveGame(GamePanel gamePanel) {
        try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream("gameState.dat"))) {
            GameState state = new GameState(
                gamePanel.getMap().getMap(),
                gamePanel.getPlayer1(),
                gamePanel.getPlayer2(),
                new ArrayList<>(gamePanel.getBullets()),
                new ArrayList<>(gamePanel.getPowerUps()),
                gamePanel.score,
                gamePanel.enemyCount,
                gamePanel.round,
                gamePanel.tankKills,
                new ArrayList<>(gamePanel.enemies)
            );
            oos.writeObject(state);
            System.out.println("Oyun kaydedildi: gameState.dat");
        } catch (IOException ex) {
            System.err.println("Oyun kaydedilemedi: " + ex.getMessage());
            ex.printStackTrace();
        }
    }

    public void loadGame(GamePanel gamePanel) {
        try (ObjectInputStream ois = new ObjectInputStream(new FileInputStream("gameState.dat"))) {
            GameState state = (GameState) ois.readObject();
            gamePanel.map = new Map(state.map, gamePanel);
            gamePanel.player1 = state.player1;
            gamePanel.player1.setGamePanel(gamePanel);
            new Thread(new PlayerTankRunnable(gamePanel.player1, gamePanel)).start();
            System.out.println("Oyuncu 1 thread’i yüklendi: Thread ID: " + Thread.currentThread().getId());
            gamePanel.player2 = state.player2;
            if (gamePanel.player2 != null) {
                gamePanel.player2.setGamePanel(gamePanel);
                new Thread(new PlayerTankRunnable(gamePanel.player2, gamePanel)).start();
                System.out.println("Oyuncu 2 thread’i yüklendi: Thread ID: " + Thread.currentThread().getId());
            }
            gamePanel.enemies = new CopyOnWriteArrayList<>();
            for (Tank enemy : state.enemies) {
                enemy.setGamePanel(gamePanel);
                gamePanel.enemies.add(enemy);
                new Thread(new EnemyTankRunnable(enemy, gamePanel)).start();
                System.out.println("Düşman tankı thread’i yüklendi: " + enemy.getPlayerType() + " Thread ID: " + Thread.currentThread().getId());
            }
            gamePanel.bullets = new CopyOnWriteArrayList<>(state.bullets);
            gamePanel.powerUps = state.powerUps;
            gamePanel.explosions = new ArrayList<>();
            gamePanel.score = state.score;
            gamePanel.tankKills = state.tankKills;
            gamePanel.enemyCount = state.enemyCount;
            gamePanel.round = state.round;
            gamePanel.twoPlayerMode = state.player2 != null;
            gamePanel.spawnPointsOccupied = new boolean[3];
            gamePanel.startGame();
            System.out.println("Oyun yüklendi: gameState.dat");
        } catch (IOException | ClassNotFoundException ex) {
            System.err.println("Oyun yüklenemedi: " + ex.getMessage());
            ex.printStackTrace();
        }
    }
}

class Tank implements Serializable {
    private int x, y, dx, dy, direction, type, speed, health, fireCooldown;
    private boolean isRed, hasStar, hasGun, hasBoat, hasHelmet, hasShovel;
    private String playerType;
    private transient BufferedImage image;
    private Color fallbackColor;
    private long helmetEndTime;
    private Random random;
    private int changeDirectionCounter;
    private final int changeDirectionInterval = 20; 
    private volatile boolean running;
    private transient GamePanel gamePanel;

    public Tank(int x, int y, int direction, String playerType, int health, GamePanel gamePanel) {
        this.x = x;
        this.y = y;
        this.direction = direction;
        this.playerType = playerType;
        this.health = health;
        this.speed = 2;
        this.fireCooldown = 0;
        this.fallbackColor = Color.GREEN;
        this.random = new Random();
        this.dx = 0;
        this.dy = 0;
        this.changeDirectionCounter = 0;
        this.running = true;
        this.gamePanel = gamePanel;
        loadImage();
    }

    public Tank(int x, int y, int direction, int type, boolean isRed, GamePanel gamePanel) {
        this.x = x;
        this.y = y;
        this.direction = direction;
        this.type = type;
        this.isRed = isRed;
        this.playerType = "ENEMY_" + System.currentTimeMillis();
        this.random = new Random();
        this.changeDirectionCounter = 0;
        this.running = true;
        this.gamePanel = gamePanel;
        switch (type) {
            case 0: // Basic Tank
                speed = 1;
                health = 1;
                fireCooldown = 30;
                fallbackColor = isRed ? Color.RED : Color.YELLOW;
                break;
            case 1: // Fast Tank
                speed = 2;
                health = 1;
                fireCooldown = 15;
                fallbackColor = isRed ? Color.RED : Color.BLUE;
                break;
            case 2: // Power Tank
                speed = 1;
                health = 1;
                fireCooldown = 12;
                fallbackColor = isRed ? Color.RED : Color.MAGENTA;
                break;
            case 3: // Armor Tank
                speed = 1;
                health = 4;
                fireCooldown = 12;
                fallbackColor = isRed ? Color.RED : Color.GRAY;
                break;
        }
        this.dx = 0;
        this.dy = 0;
        loadImage();
    }

    public void setGamePanel(GamePanel gamePanel) {
        this.gamePanel = gamePanel;
    }

    private void loadImage() {
        String imagePath = "/resources/";
        try {
            if (playerType.equals("PLAYER1")) {
                imagePath += "player1.png";
            } else if (playerType.equals("PLAYER2")) {
                imagePath += "player2.png";
            } else {
                String prefix = isRed ? "red_" : "";
                switch (type) {
                    case 0: imagePath += prefix + "basic_tank.png"; break;
                    case 1: imagePath += prefix + "fast_tank.png"; break;
                    case 2: imagePath += prefix + "power_tank.png"; break;
                    case 3: imagePath += prefix + "armor_tank.png"; break;
                    default: imagePath += "basic_tank.png";
                }
            }
            System.out.println("Attempting to load image: " + getClass().getResource(imagePath));
            image = ImageIO.read(getClass().getResource(imagePath));
        } catch (IOException e) {
            System.err.println("Hata: Resim dosyası yüklenemedi: " + imagePath);
            e.printStackTrace();
            image = null;
        }
    }

    public void move(Map map, Random random, Tank player1, Tank player2) {
        int baseSpeed = map.isIce(x, y) ? speed + 1 : speed;
        int moveSpeed = map.isWater(x, y) ? baseSpeed / 2 : baseSpeed;

        if (playerType.startsWith("ENEMY")) {
            changeDirectionCounter++;
            double chaseProbability = 0.4; 
            boolean chaseTarget = random.nextDouble() < chaseProbability;
            int targetX = -1, targetY = -1;

            if (chaseTarget) {
                double distToPlayer1 = player1 != null && player1.getHealth() > 0 ?
                    Math.sqrt(Math.pow(x - player1.getX(), 2) + Math.pow(y - player1.getY(), 2)) : Double.MAX_VALUE;
                double distToPlayer2 = player2 != null && player2.getHealth() > 0 ?
                    Math.sqrt(Math.pow(x - player2.getX(), 2) + Math.pow(y - player2.getY(), 2)) : Double.MAX_VALUE;
                double distToBase = Math.sqrt(Math.pow(x - 6 * 32, 2) + Math.pow(y - 12 * 32, 2));

                if (distToPlayer1 < distToPlayer2 && distToPlayer1 < 200 && player1 != null && player1.getHealth() > 0 && checkLineOfSight(player1.getX(), player1.getY(), map)) {
                    targetX = player1.getX();
                    targetY = player1.getY();
                } else if (distToPlayer2 < 200 && player2 != null && player2.getHealth() > 0 && checkLineOfSight(player2.getX(), player2.getY(), map)) {
                    targetX = player2.getX();
                    targetY = player2.getY();
                } else if (distToBase < 300 && checkLineOfSight(6 * 32, 12 * 32, map)) {
                    targetX = 6 * 32;
                    targetY = 12 * 32;
                }
            }

            if (targetX != -1 && targetY != -1) {
                int dxTemp = 0, dyTemp = 0;
                if (Math.abs(targetX - x) > Math.abs(targetY - y)) {
                    dxTemp = targetX > x ? 1 : -1;
                    direction = dxTemp > 0 ? 1 : 3;
                } else {
                    dyTemp = targetY > y ? 1 : -1;
                    direction = dyTemp > 0 ? 2 : 0;
                }
                int newX = x + dxTemp * moveSpeed;
                int newY = y + dyTemp * moveSpeed;
                if (newX >= 0 && newX < 416 && newY >= 0 && newY < 416 && !map.isCollision(newX, newY, hasBoat)) {
                    x = newX;
                    y = newY;
                    dx = dxTemp;
                    dy = dyTemp;
                } else {
                    changeDirectionCounter = changeDirectionInterval;
                }
            } else if (changeDirectionCounter >= changeDirectionInterval || map.isCollision(x + dx * moveSpeed, y + dy * moveSpeed, hasBoat)) {
                int[] directions = {0, 1, 2, 3};
                int newDirection = directions[random.nextInt(4)];
                dx = 0;
                dy = 0;
                if (newDirection == 0) dy = -1;
                else if (newDirection == 1) dx = 1;
                else if (newDirection == 2) dy = 1;
                else if (newDirection == 3) dx = -1;

                int newX = x + dx * moveSpeed;
                int newY = y + dy * moveSpeed;
                if (newX >= 0 && newX < 416 && newY >= 0 && newY < 416 && !map.isCollision(newX, newY, hasBoat)) {
                    x = newX;
                    y = newY;
                    direction = newDirection;
                }
                changeDirectionCounter = 0;
            } else {
                int newX = x + dx * moveSpeed;
                int newY = y + dy * moveSpeed;
                if (newX >= 0 && newX < 416 && newY >= 0 && newY < 416 && !map.isCollision(newX, newY, hasBoat)) {
                    x = newX;
                    y = newY;
                } else {
                    changeDirectionCounter = changeDirectionInterval;
                }
            }
        } else {
            int newX = x + dx * moveSpeed;
            int newY = y + dy * moveSpeed;
            if (newX >= 0 && newX < 416 && newY >= 0 && newY < 416 && !map.isCollision(newX, newY, hasBoat)) {
                x = newX;
                y = newY;
            }
        }
    }

    public Bullet checkAndShoot(Tank player1, Tank player2, Map map) {
        if (fireCooldown > 0 || !playerType.startsWith("ENEMY")) {
            return null;
        }

        double distToPlayer1 = player1 != null && player1.getHealth() > 0 ?
            Math.sqrt(Math.pow(x - player1.getX(), 2) + Math.pow(y - player1.getY(), 2)) : Double.MAX_VALUE;
        double distToPlayer2 = player2 != null && player2.getHealth() > 0 ?
            Math.sqrt(Math.pow(x - player2.getX(), 2) + Math.pow(y - player2.getY(), 2)) : Double.MAX_VALUE;
        double distToBase = Math.sqrt(Math.pow(x - 6 * 32, 2) + Math.pow(y - 12 * 32, 2));

        double fireProbability = (distToPlayer1 < 150 || distToPlayer2 < 150) ? 0.3 : 0.2; // Reduced firing probability
        if (random.nextDouble() < fireProbability) {
            int targetX = -1, targetY = -1;
            if (distToPlayer1 < distToPlayer2 && player1 != null && player1.getHealth() > 0 && checkLineOfSight(player1.getX(), player1.getY(), map)) {
                targetX = player1.getX();
                targetY = player1.getY();
            } else if (player2 != null && player2.getHealth() > 0 && checkLineOfSight(player2.getX(), player2.getY(), map)) {
                targetX = player2.getX();
                targetY = player2.getY();
            } else if (checkLineOfSight(6 * 32, 12 * 32, map)) {
                targetX = 6 * 32;
                targetY = 12 * 32;
            }
            if (targetX != -1) {
                int dx = targetX - x;
                int dy = targetY - y;
                int newDirection = Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? 1 : 3) : (dy > 0 ? 2 : 0);
                direction = newDirection;
                Bullet bullet = shoot();
                if (bullet != null) {
                    return bullet;
                }
            }
        }
        return null;
    }

    private boolean checkLineOfSight(int targetX, int targetY, Map map) {
        int tileX = (x + 16) / 32;
        int tileY = (y + 16) / 32;
        int targetTileX = (targetX + 16) / 32;
        int targetTileY = (targetY + 16) / 32;

        if (targetTileX < 0 || targetTileX >= 13 || targetTileY < 0 || targetTileY >= 13) {
            return false;
        }

        int dx = Math.abs(targetTileX - tileX);
        int dy = Math.abs(targetTileY - tileY);
        int sx = tileX < targetTileX ? 1 : -1;
        int sy = tileY < targetTileY ? 1 : -1;
        int err = dx - dy;

        while (true) {
            if (tileX == targetTileX && tileY == targetTileY) return true;
            int mapCode = map.getMap()[tileY][tileX];
            if (mapCode == 1 || mapCode == 2 || mapCode == 4) return false;
            int e2 = 2 * err;
            if (e2 > -dy) {
                err -= dy;
                tileX += sx;
            }
            if (e2 < dx) {
                err += dx;
                tileY += sy;
            }
            if (tileX < 0 || tileX >= 13 || tileY < 0 || tileY >= 13) return false;
        }
    }

    public Bullet shoot() {
        if (fireCooldown > 0 || direction < 0) {
            System.out.println(playerType + " ateş edemedi: fireCooldown=" + fireCooldown + ", direction=" + direction);
            return null;
        }
        int bulletSpeed;
        if (playerType.startsWith("PLAYER")) {
            bulletSpeed = 11;
            if (hasStar) bulletSpeed = (int) (bulletSpeed * 1.5);
            fireCooldown = 10;
        } else {
            switch (type) {
                case 0: bulletSpeed = 11; break;
                case 1: bulletSpeed = 22; break;
                case 2: bulletSpeed = 34; break;
                case 3: bulletSpeed = 22; break;
                default: bulletSpeed = 11;
            }
            fireCooldown = type == 0 ? 30 : type == 1 ? 15 : type == 2 ? 12 : 12;
        }
        Bullet bullet = new Bullet(x + 12, y + 12, direction, playerType, hasGun ? 2 : 1, bulletSpeed);
        System.out.println(playerType + " mermi oluşturdu: Bullet at (" + bullet.getX() + ", " + bullet.getY() + ")");
        return bullet;
    }

    public void update(Map map, CopyOnWriteArrayList<Bullet> bullets) {
        if (playerType.startsWith("PLAYER")) {
            int baseSpeed = map.isIce(x, y) ? speed + 1 : speed;
            int moveSpeed = map.isWater(x, y) ? baseSpeed / 2 : baseSpeed;
            int newX = x + dx * moveSpeed;
            int newY = y + dy * moveSpeed;
            if (newX >= 0 && newX < 416 && newY >= 0 && newY < 416 && !map.isCollision(newX, newY, hasBoat)) {
                x = newX;
                y = newY;
            }
        }
        if (fireCooldown > 0) fireCooldown--;
        if (System.currentTimeMillis() > helmetEndTime) hasHelmet = false;
    }

    public void draw(Graphics g, Map map) {
        Graphics2D g2d = (Graphics2D) g;
        float alpha = map.isTree(x, y) ? 0.5f : 1.0f;
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        if (image != null) {
            double rotation = direction == 0 ? 0 : direction == 1 ? Math.PI / 2 : direction == 2 ? Math.PI : -Math.PI / 2;
            g2d.rotate(rotation, x + 16, y + 16);
            g2d.drawImage(image, x, y, 32, 32, null);
            g2d.rotate(-rotation, x + 16, y + 16);
        } else {
            g2d.setColor(fallbackColor);
            g2d.fillRect(x, y, 32, 32);
        }
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
        if (hasHelmet) {
            g.setColor(Color.WHITE);
            g.drawRect(x, y, 32, 32);
        }
    }

    public boolean checkPowerUpCollision(PowerUp powerUp) {
        return x < powerUp.getX() + 16 && x + 32 > powerUp.getX() && y < powerUp.getY() + 16 && y + 32 > powerUp.getY();
    }

    public void applyPowerUp(PowerUp powerUp, GamePanel gamePanel) {
        switch (powerUp.getType()) {
            case 0: hasStar = true; break;
            case 1: gamePanel.destroyAllEnemies(); break;
            case 2: hasGun = true; break;
            case 3: hasHelmet = true; helmetEndTime = System.currentTimeMillis() + 10000; break;
            case 4: gamePanel.freezeEnemies(); break;
            case 5: gamePanel.shieldBase(); hasShovel = true; break;
        }
    }

    public void stop() {
        running = false;
    }

    public int getX() { return x; }
    public int getY() { return y; }
    public int getHealth() { return health; }
    public String getPlayerType() { return playerType; }
    public int getType() { return type; }
    public void setHealth(int health) {
        this.health = health;
    }
    public void setDirection(int direction) {
        this.direction = direction;
        this.dx = 0;
        this.dy = 0;
        if (direction == 0) dy = -1;
        else if (direction == 1) dx = 1;
        else if (direction == 2) dy = 1;
        else if (direction == 3) dx = -1;
    }
    public void stopMoving() {
        this.dx = 0;
        this.dy = 0;
    }
    public boolean isRed() { return isRed; }
    public boolean hasHelmet() { return hasHelmet; }
    public void setFireCooldown(int cooldown) {
        this.fireCooldown = cooldown;
    }
    public int getFireCooldown() {
        return fireCooldown;
    }
    public boolean isRunning() { return running; }
}

class Bullet implements Serializable {
    private int x, y, direction, speed, damage;
    private String owner;
    private transient BufferedImage image;
    private Random random;

    public Bullet(int x, int y, int direction, String owner, int damage, int speed) {
        this.x = x;
        this.y = y;
        this.direction = direction;
        this.owner = owner;
        this.speed = speed;
        this.damage = damage;
        this.random = new Random();
        loadImage();
    }

    private void loadImage() {
        try {
            System.out.println("Attempting to load bullet image: " + getClass().getResource("/resources/bullet.png"));
            image = ImageIO.read(getClass().getResource("/resources/bullet.png"));
        } catch (IOException e) {
            System.err.println("Hata: Mermi resmi yüklenemedi: /resources/bullet.png");
            e.printStackTrace();
            image = null;
        }
    }

    public void move() {
        if (direction == 0) y -= speed;
        else if (direction == 1) x += speed;
        else if (direction == 2) y += speed;
        else if (direction == 3) x -= speed;
    }

    public boolean checkCollision(Map map, Tank player1, Tank player2, CopyOnWriteArrayList<Tank> enemies, ArrayList<PowerUp> powerUps, GamePanel gamePanel, ArrayList<Tank> enemiesToRemove) {
        move();
        if (x < 0 || x > 416 || y < 0 || y > 416) return true;
        if (map.checkBulletCollision(x, y, this)) {
            return true;
        }
        ArrayList<Bullet> bulletsToRemove = new ArrayList<>();
        for (Bullet other : gamePanel.getBullets()) {
            if (!this.equals(other) && x >= other.x - 8 && x <= other.x + 8 && y >= other.y - 8 && y <= other.y + 8) {
                System.out.println("Mermi çarpışması: (" + x + ", " + y + ")");
                bulletsToRemove.add(other);
                bulletsToRemove.add(this);
                gamePanel.addExplosion(x, y);
                break;
            }
        }
        gamePanel.getBullets().removeAll(bulletsToRemove);
        if (owner.startsWith("PLAYER")) {
            for (Tank enemy : enemies) {
                if (x >= enemy.getX() && x <= enemy.getX() + 32 && y >= enemy.getY() && y <= enemy.getY() + 32) {
                    if (!enemy.hasHelmet()) {
                        enemy.setHealth(enemy.getHealth() - damage);
                        if (enemy.getHealth() <= 0) {
                            gamePanel.addExplosion(enemy.getX(), enemy.getY());
                            enemiesToRemove.add(enemy);
                            enemy.stop();
                            int points = enemy.getType() == 0 ? 100 : enemy.getType() == 1 ? 200 : enemy.getType() == 2 ? 300 : 400;
                            gamePanel.addScore(points, enemy.getType());
                            if (enemy.isRed()) {
                                int px, py, tileX, tileY;
                                do {
                                    px = random.nextInt(416) + 16;
                                    py = random.nextInt(416) + 16;
                                    tileX = px / 32;
                                    tileY = py / 32;
                                } while (tileX < 0 || tileX >= 13 || tileY < 0 || tileY >= 13 || map.getMap()[tileY][tileX] != 0);
                                synchronized (powerUps) {
                                    powerUps.add(new PowerUp(px, py, random.nextInt(6)));
                                }
                            }
                        }
                    }
                    return true;
                }
            }
        } else {
            if (player1 != null && x >= player1.getX() && x <= player1.getX() + 32 && y >= player1.getY() && y <= player1.getY() + 32) {
                if (!player1.hasHelmet()) {
                    player1.setHealth(player1.getHealth() - 1);
                    gamePanel.addExplosion(player1.getX(), player1.getY());
                    if (player1.getHealth() <= 0 && gamePanel.twoPlayerMode && player2 != null && player2.getHealth() > 0) {
                        player1.stop();
                        gamePanel.respawnPlayer(player1);
                    } else if (player1.getHealth() <= 0) {
                        player1.stop();
                        gamePanel.gameOver();
                    } else {
                        gamePanel.respawnPlayer(player1);
                    }
                }
                return true;
            }
            if (player2 != null && x >= player2.getX() && x <= player2.getX() + 32 && y >= player2.getY() && y <= player2.getY() + 32) {
                if (!player2.hasHelmet()) {
                    player2.setHealth(player2.getHealth() - 1);
                    gamePanel.addExplosion(player2.getX(), player2.getY());
                    if (player2.getHealth() <= 0 && gamePanel.twoPlayerMode && player1 != null && player1.getHealth() > 0) {
                        player2.stop();
                        gamePanel.respawnPlayer(player2);
                    } else if (player2.getHealth() <= 0) {
                        player2.stop();
                        player2 = null;
                        if (player1.getHealth() <= 0) gamePanel.gameOver();
                    } else {
                        gamePanel.respawnPlayer(player2);
                    }
                }
                return true;
            }
        }
        return false;
    }

    public void draw(Graphics g) {
        if (image != null) {
            Graphics2D g2d = (Graphics2D) g;
            g2d.drawImage(image, x, y, 8, 8, null);
        } else {
            g.setColor(owner.startsWith("PLAYER") ? Color.BLACK : Color.RED);
            g.fillOval(x, y, 8, 8);
        }
    }

    public int getDamage() { return damage; }
    public String getOwner() { return owner; }
    public int getX() { return x; }
    public int getY() { return y; }
}

class Explosion implements Serializable {
    private int x, y;
    private long endTime;
    private transient BufferedImage image;

    public Explosion(int x, int y) {
        this.x = x;
        this.y = y;
        this.endTime = System.currentTimeMillis() + 500;
        loadImage();
    }

    private void loadImage() {
        try {
            System.out.println("Attempting to load explosion image: " + getClass().getResource("/resources/explosion.png"));
            image = ImageIO.read(getClass().getResource("/resources/explosion.png"));
        } catch (IOException e) {
            System.err.println("Hata: Patlama resmi yüklenemedi: /resources/explosion.png");
            e.printStackTrace();
            image = null;
        }
    }

    public void draw(Graphics g) {
        if (image != null) {
            g.drawImage(image, x, y, 32, 32, null);
        } else {
            g.setColor(Color.ORANGE);
            g.fillOval(x, y, 32, 32);
        }
    }

    public long getEndTime() {
        return endTime;
    }
}

class Map implements Serializable {
    private int[][] map;
    private final int[][] originalBaseState = new int[2][3];
    private boolean baseShielded;
    private transient BufferedImage brickImage, steelImage, treeImage, waterImage, iceImage, baseImage;
    private GamePanel gamePanel;
    private final int[][] initialMap = {
        {0, 0, 0, 2, 0, 0, 0, 0, 0, 2, 0, 0, 0},
        {5, 5, 5, 2, 0, 0, 0, 0, 0, 1, 5, 5, 5},
        {5, 5, 5, 3, 3, 3, 0, 1, 0, 1, 0, 1, 2},
        {5, 5, 5, 0, 1, 0, 1, 0, 1, 0, 1, 0, 5},
        {5, 5, 5, 0, 1, 1, 1, 0, 1, 0, 1, 0, 5},
        {5, 5, 5, 0, 0, 0, 1, 0, 1, 0, 1, 0, 5},
        {5, 5, 5, 0, 1, 1, 1, 0, 1, 1, 1, 0, 5},
        {2, 0, 1, 1, 1, 0, 1, 0, 0, 0, 0, 0, 2},
        {3, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 3},
        {3, 1, 0, 1, 2, 2, 1, 1, 1, 2, 2, 1, 3},
        {3, 1, 2, 1, 0, 0, 1, 1, 1, 0, 0, 1, 3},
        {3, 1, 0, 1, 0, 0, 1, 0, 0, 0, 0, 1, 3},
        {0, 3, 3, 0, 0, 1, 6, 1, 1, 0, 0, 0, 3}
    };

    public Map(int[][] map, GamePanel gamePanel) {
        this.gamePanel = gamePanel;
        this.map = new int[13][13];
        for (int y = 0; y < 13; y++) {
            for (int x = 0; x < 13; x++) {
                this.map[y][x] = map[y][x];
            }
        }
        baseShielded = false;
        saveOriginalBaseState();
        loadImages();
    }

    private void saveOriginalBaseState() {
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 3; j++) {
                originalBaseState[i][j] = map[11 + i][5 + j];
            }
        }
    }

    private void loadImages() {
        try {
            System.out.println("Attempting to load brick image: " + getClass().getResource("/resources/brick.png"));
            brickImage = ImageIO.read(getClass().getResource("/resources/brick.png"));
            System.out.println("Attempting to load steel image: " + getClass().getResource("/resources/steel.png"));
            steelImage = ImageIO.read(getClass().getResource("/resources/steel.png"));
            System.out.println("Attempting to load tree image: " + getClass().getResource("/resources/tree.png"));
            treeImage = ImageIO.read(getClass().getResource("/resources/tree.png"));
            System.out.println("Attempting to load water image: " + getClass().getResource("/resources/water.png"));
            waterImage = ImageIO.read(getClass().getResource("/resources/water.png"));
            System.out.println("Attempting to load ice image: " + getClass().getResource("/resources/ice.png"));
            iceImage = ImageIO.read(getClass().getResource("/resources/ice.png"));
            System.out.println("Attempting to load base image: " + getClass().getResource("/resources/base.png"));
            baseImage = ImageIO.read(getClass().getResource("/resources/base.png"));
        } catch (IOException e) {
            System.err.println("Hata: Resim dosyası yüklenemedi.");
            e.printStackTrace();
        }
    }

    public void generateRandomMap() {
        map = new int[13][13];
        Random random = new Random();
        for (int y = 0; y < 13; y++) {
            for (int x = 0; x < 13; x++) {
                if (y == 12 && x == 6) {
                    map[y][x] = 6;
                } else if (y == 11 && (x == 5 || x == 6 || x == 7)) {
                    map[y][x] = initialMap[y][x];
                } else if (y == 12 && (x == 5 || x == 7)) {
                    map[y][x] = initialMap[y][x];
                } else if (y <= 1 && (x == 0 || x == 6 || x == 12)) {
                    map[y][x] = 0;
                } else if (y == 0 || y == 12 || x == 0 || x == 12) {
                    map[y][x] = 2;
                } else {
                    double r = random.nextDouble();
                    if (r < 0.1) map[y][x] = 1;
                    else if (r < 0.15) map[y][x] = 2;
                    else if (r < 0.25) map[y][x] = 3;
                    else if (r < 0.35) map[y][x] = 4;
                    else if (r < 0.45) map[y][x] = 5;
                    else map[y][x] = 0;
                }
            }
        }
        saveOriginalBaseState();
    }

    public void shieldBase() {
        baseShielded = true;
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 3; j++) {
                if (originalBaseState[i][j] == 1) {
                    map[11 + i][5 + j] = 2;
                }
            }
        }
    }

    public void unshieldBase() {
        if (!baseShielded) return;
        baseShielded = false;
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 3; j++) {
                map[11 + i][5 + j] = originalBaseState[i][j];
            }
        }
    }

    public synchronized boolean isCollision(int x, int y, boolean hasBoat) {
        int tileX = (x + 16) / 32;
        int tileY = (y + 16) / 32;
        if (tileX < 0 || tileX >= 13 || tileY < 0 || tileY >= 13) return true;
        int mapCode = map[tileY][tileX];
        return mapCode == 1 || mapCode == 2 || mapCode == 6 || (mapCode == 4 && !hasBoat);
    }

    public boolean isTree(int x, int y) {
        int tileX = (x + 16) / 32;
        int tileY = (y + 16) / 32;
        return tileX >= 0 && tileX < 13 && tileY >= 0 && tileY < 13 && map[tileY][tileX] == 3;
    }

    public boolean isIce(int x, int y) {
        int tileX = (x + 16) / 32;
        int tileY = (y + 16) / 32;
        return tileX >= 0 && tileX < 13 && tileY >= 0 && tileY < 13 && map[tileY][tileX] == 5;
    }

    public boolean isWater(int x, int y) {
        int tileX = (x + 16) / 32;
        int tileY = (y + 16) / 32;
        return tileX >= 0 && tileX < 13 && tileY >= 0 && tileY < 13 && map[tileY][tileX] == 4;
    }

    public synchronized boolean checkBulletCollision(int x, int y, Bullet bullet) {
        int tileX = x / 32;
        int tileY = y / 32;
        if (tileX < 0 || tileX >= 13 || tileY < 0 || tileY >= 13) return true;
        if (map[tileY][tileX] == 1) {
            gamePanel.addExplosion(tileX * 32, tileY * 32);
            map[tileY][tileX] = 0;
            return true;
        } else if (map[tileY][tileX] == 2) {
            gamePanel.addExplosion(tileX * 32, tileY * 32);
            if (bullet.getDamage() >= 2) {
                map[tileY][tileX] = 0;
            }
            return true;
        } else if (map[tileY][tileX] == 6) {
            gamePanel.addExplosion(tileX * 32, tileY * 32);
            map[tileY][tileX] = 0;
            if (gamePanel != null) {
                gamePanel.gameOver();
            }
            return true;
        }
        return false;
    }

    public synchronized int[][] getMap() { return map; }

    public void draw(Graphics g) {
        for (int y = 0; y < 13; y++) {
            for (int x = 0; x < 13; x++) {
                int mapCode = map[y][x];
                BufferedImage currentImage = null;
                Color fallbackColor = null;
                switch (mapCode) {
                    case 1: currentImage = brickImage; fallbackColor = Color.ORANGE; break;
                    case 2: currentImage = steelImage; fallbackColor = Color.GRAY; break;
                    case 3: currentImage = treeImage; fallbackColor = Color.GREEN.darker(); break;
                    case 4: currentImage = waterImage; fallbackColor = Color.BLUE; break;
                    case 5: currentImage = iceImage; fallbackColor = Color.CYAN; break;
                    case 6: currentImage = baseImage; fallbackColor = Color.RED; break;
                }
                if (currentImage != null) {
                    g.drawImage(currentImage, x * 32, y * 32, 32, 32, null);
                } else if (fallbackColor != null) {
                    g.setColor(fallbackColor);
                    g.fillRect(x * 32, y * 32, 32, 32);
                }
            }
        }
    }
}

class PowerUp implements Serializable {
    private int x, y, type;
    private transient BufferedImage image;

    public PowerUp(int x, int y, int type) {
        this.x = x;
        this.y = y;
        this.type = type;
        loadImage();
    }

    private void loadImage() {
        try {
            String imagePath;
            switch (type) {
                case 0: imagePath = "/resources/star.png"; break;
                case 1: imagePath = "/resources/gun.png"; break;
                case 2: imagePath = "/resources/powerup_tank.png"; break;
                case 3: imagePath = "/resources/helmet.png"; break;
                case 4: imagePath = "/resources/clock.png"; break;
                case 5: imagePath = "/resources/shovel.png"; break;
                case 6: imagePath = "/resources/bomb.png"; break;
                default: imagePath = "/resources/star.png";
            }
            System.out.println("Attempting to load power-up image: " + getClass().getResource(imagePath));
            image = ImageIO.read(getClass().getResource(imagePath));
        } catch (IOException e) {
            System.err.println("Hata: Power-up resmi yüklenemedi: /resources/type_" + type + ".png");
            e.printStackTrace();
            image = null;
        }
    }

    public void draw(Graphics g) {
        if (image != null) {
            g.drawImage(image, x, y, 16, 16, null);
        } else {
            g.setColor(Color.YELLOW);
            g.fillRect(x, y, 16, 16);
        }
    }

    public int getX() { return x; }
    public int getY() { return y; }
    public int getType() { return type; }
}

class GameState implements Serializable {
    int[][] map;
    Tank player1, player2;
    ArrayList<Bullet> bullets;
    ArrayList<PowerUp> powerUps;
    int score, enemyCount, round;
    int[] tankKills;
    ArrayList<Tank> enemies;

    public GameState(int[][] map, Tank player1, Tank player2, ArrayList<Bullet> bullets, ArrayList<PowerUp> powerUps,
                     int score, int enemyCount, int round, int[] tankKills, ArrayList<Tank> enemies) {
        this.map = map;
        this.player1 = player1;
        this.player2 = player2;
        this.bullets = bullets;
        this.powerUps = powerUps;
        this.score = score;
        this.enemyCount = enemyCount;
        this.round = round;
        this.tankKills = tankKills;
        this.enemies = enemies;
    }
}