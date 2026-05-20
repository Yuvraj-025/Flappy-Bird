import javax.swing.*;
import java.awt.Component;
import java.awt.Color;
import java.awt.Font;
import java.awt.Frame;
import java.awt.event.*;
import java.io.*;
import java.util.*;

public class FlappyBird {
    // Grid settings
    private static final int WIDTH = 80;
    private static final int HEIGHT = 20;
    private static final int GROUND_Y = HEIGHT - 2;
    private static final int BIRD_X = 15;

    // Physics settings
    private static final double GRAVITY = 0.35;
    private static final double JUMP_STRENGTH = -1.6;

    // Game state
    private static double birdY = HEIGHT / 2.0;
    private static double birdVelocity = 0;
    private static List<Pipe> pipes = new ArrayList<>();
    private static int score = 0;
    private static int highScore = 0;
    private static int speedLevel = 1;
    private static int tickDelay = 100; // ms
    private static long tickCount = 0;

    private static boolean gameStarted = false;
    private static boolean gameOver = false;
    private static final String HIGH_SCORE_FILE = "highscore.txt";

    // Input flags (AWT listener set)
    private static volatile boolean shouldFlap = false;
    private static volatile boolean shouldReset = false;
    private static volatile boolean shouldQuit = false;

    // Terminal colors (ANSI 256-color)
    private static final String ANSI_RESET = "\u001B[0m";
    private static final String ANSI_BOLD = "\u001B[1m";

    // Text foreground colors
    private static final String FG_CYAN = "\u001B[38;5;51m";
    private static final String FG_GOLD = "\u001B[38;5;220m";
    private static final String FG_WHITE = "\u001B[38;5;255m";
    private static final String FG_GRAY = "\u001B[38;5;244m";
    private static final String FG_GREEN = "\u001B[38;5;46m";
    private static final String FG_RED = "\u001B[38;5;196m";

    // Cell colors for grid
    private static final String BG_SKY = "\u001B[48;5;39m";       // Sky blue
    private static final String BG_CLOUD = "\u001B[48;5;255m";     // Pure white
    private static final String BG_PIPE = "\u001B[48;5;34m";       // Green
    private static final String BG_PIPE_DARK = "\u001B[48;5;28m";  // Dark Green for borders
    private static final String BG_GRASS = "\u001B[48;5;40m";      // Green grass top
    private static final String BG_GROUND = "\u001B[48;5;94m";     // Brown dirt
    private static final String BG_BANNER = "\u001B[48;5;236m";     // Dark gray banner

    private static final Random random = new Random();
    private static JDialog controllerDialog;

    // Pipe class
    static class Pipe {
        int x;
        int gapY;
        int gapSize = 6;
        int width = 7;
        boolean passed = false;

        Pipe(int x, int gapY) {
            this.x = x;
            this.gapY = gapY;
        }
    }

    // Grid Cell class for rendering buffer
    static class Cell {
        String bg = BG_SKY;
        String fg = "";
        char ch = ' ';

        void set(String bg, String fg, char ch) {
            this.bg = bg;
            this.fg = fg;
            this.ch = ch;
        }

        void reset() {
            this.bg = BG_SKY;
            this.fg = "";
            this.ch = ' ';
        }
    }

    private static final Cell[][] grid = new Cell[HEIGHT][WIDTH];

    public static void main(String[] args) {
        // Initialize grid
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                grid[y][x] = new Cell();
            }
        }

        loadHighScore();
        resetGame();
        setupControllerWindow();

        // ANSI escape code to clear screen completely on start
        System.out.print("\033[2J\033[H");
        System.out.flush();

        // Main game loop
        while (!shouldQuit) {
            long startTime = System.currentTimeMillis();

            if (shouldReset) {
                resetGame();
                shouldReset = false;
            }

            if (shouldFlap) {
                if (!gameStarted) {
                    gameStarted = true;
                }
                if (!gameOver) {
                    birdVelocity = JUMP_STRENGTH;
                }
                shouldFlap = false;
            }

            updatePhysics();
            renderGame();

            long elapsed = System.currentTimeMillis() - startTime;
            long sleepTime = tickDelay - elapsed;
            if (sleepTime > 0) {
                try {
                    Thread.sleep(sleepTime);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        // Cleanup
        if (controllerDialog != null) {
            controllerDialog.dispose();
        }
        System.out.print("\033[2J\033[H"); // Clear terminal on exit
        System.out.flush();
        System.exit(0);
    }

    private static void resetGame() {
        birdY = HEIGHT / 2.0;
        birdVelocity = 0;
        pipes.clear();
        score = 0;
        speedLevel = 1;
        tickDelay = 100;
        tickCount = 0;
        gameOver = false;
        gameStarted = false;
        
        // Spawn first pipe far to the right to give the user time
        spawnPipe(WIDTH + 10);
    }

    private static void spawnPipe(int startX) {
        // Safe gap height calculation
        int minGapY = 2;
        int maxGapY = GROUND_Y - 6 - 2; // gap size 6, 2 border offset
        int gapY = minGapY + random.nextInt(maxGapY - minGapY + 1);
        pipes.add(new Pipe(startX, gapY));
    }

    private static void updatePhysics() {
        tickCount++;

        if (!gameStarted) {
            // Hover bird gently before start
            birdY = (HEIGHT / 2.0) + Math.sin(tickCount * 0.2) * 1.5;
            return;
        }

        // Apply gravity to velocity
        birdVelocity += GRAVITY;
        
        // If game is over, the bird falls but pipes don't move
        if (gameOver) {
            birdY = Math.min(GROUND_Y - 1, birdY + birdVelocity);
            return;
        }

        // Update bird height
        birdY += birdVelocity;

        // Ceiling collision
        if (birdY < 0) {
            birdY = 0;
            birdVelocity = 0;
            triggerGameOver();
        }

        // Ground collision
        if (birdY >= GROUND_Y - 1) {
            birdY = GROUND_Y - 1;
            birdVelocity = 0;
            triggerGameOver();
        }

        // Move pipes and check collisions
        int roundedBirdY = (int) Math.round(birdY);
        List<Pipe> toRemove = new ArrayList<>();

        for (Pipe pipe : pipes) {
            pipe.x--;

            // Collision check
            if (BIRD_X >= pipe.x && BIRD_X < pipe.x + pipe.width) {
                if (roundedBirdY < pipe.gapY || roundedBirdY >= pipe.gapY + pipe.gapSize) {
                    triggerGameOver();
                }
            }

            // Score check
            if (!pipe.passed && pipe.x + pipe.width <= BIRD_X) {
                pipe.passed = true;
                score++;
                if (score > highScore) {
                    highScore = score;
                    saveHighScore();
                }
                updateDifficulty();
            }

            // Mark for removal if off-screen
            if (pipe.x + pipe.width < 0) {
                toRemove.add(pipe);
            }
        }

        pipes.removeAll(toRemove);

        // Spawn new pipe if needed
        if (!pipes.isEmpty()) {
            Pipe lastPipe = pipes.get(pipes.size() - 1);
            if (lastPipe.x <= WIDTH - 35) {
                spawnPipe(WIDTH);
            }
        }
    }

    private static void updateDifficulty() {
        // Increase speed level every 5 points
        speedLevel = 1 + (score / 5);
        // Decrease tick delay (speed up)
        tickDelay = Math.max(40, 110 - (speedLevel * 10));
    }

    private static void triggerGameOver() {
        if (!gameOver) {
            gameOver = true;
        }
    }

    private static void renderGame() {
        // Reset grid
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                grid[y][x].reset();
            }
        }

        // Draw Parallax Clouds
        drawClouds();

        // Draw Pipes
        for (Pipe pipe : pipes) {
            drawPipe(pipe);
        }

        // Draw Ground
        for (int x = 0; x < WIDTH; x++) {
            grid[GROUND_Y][x].set(BG_GRASS, "", ' ');
            grid[GROUND_Y + 1][x].set(BG_GROUND, "", ' ');
        }

        // Draw Bird
        int roundedBirdY = (int) Math.round(birdY);
        if (roundedBirdY >= 0 && roundedBirdY < GROUND_Y) {
            String birdFg = FG_GOLD + ANSI_BOLD;
            char birdChar = '►';
            if (gameOver) {
                birdFg = FG_RED + ANSI_BOLD;
                birdChar = 'X';
            }
            grid[roundedBirdY][BIRD_X].set(BG_SKY, birdFg, birdChar);
        }

        // Draw Screen Overlays (Start / Game Over Screen)
        if (!gameStarted) {
            drawStartScreen();
        } else if (gameOver) {
            drawGameOverScreen();
        }

        // Construct complete screen string
        StringBuilder sb = new StringBuilder();
        sb.append("\033[H"); // Cursor to home position
        sb.append(buildHeader());

        String lastBg = "";
        String lastFg = "";

        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                Cell c = grid[y][x];
                
                // Color output optimizer: only output color changes to prevent console lag
                if (!c.bg.equals(lastBg) || !c.fg.equals(lastFg)) {
                    sb.append(c.bg).append(c.fg);
                    lastBg = c.bg;
                    lastFg = c.fg;
                }
                sb.append(c.ch);
            }
            sb.append("\n");
        }
        
        sb.append(ANSI_RESET);
        sb.append("\n");
        sb.append("   " + FG_CYAN + ANSI_BOLD + "👉 INPUT ACTIVE:" + ANSI_RESET + " Start pressing [SPACEBAR] to play!\n");
        sb.append("   " + FG_GRAY + "Controls: [SPACEBAR] to Flap | [R] to Restart | [Q] to Quit" + ANSI_RESET + "\n");
        
        System.out.print(sb.toString());
        System.out.flush();
    }

    private static void drawClouds() {
        // Simple parallax scrolling formula based on tickCount
        int offset = (int) (tickCount / 5) % 120;
        
        // Draw cloud pixels at relative coordinates
        for (int x = 0; x < WIDTH; x++) {
            int virtualX = (x + offset) % 120;
            
            // Cloud 1
            if (virtualX >= 10 && virtualX <= 25) {
                if (isCloudY(virtualX - 10, 3)) grid[3][x].set(BG_CLOUD, "", ' ');
                if (isCloudY(virtualX - 10, 4)) grid[4][x].set(BG_CLOUD, "", ' ');
            }
            
            // Cloud 2
            if (virtualX >= 60 && virtualX <= 78) {
                if (isCloudY(virtualX - 60, 2)) grid[2][x].set(BG_CLOUD, "", ' ');
                if (isCloudY(virtualX - 60, 3)) grid[3][x].set(BG_CLOUD, "", ' ');
            }

            // Cloud 3
            if (virtualX >= 95 && virtualX <= 110) {
                if (isCloudY(virtualX - 95, 4)) grid[4][x].set(BG_CLOUD, "", ' ');
                if (isCloudY(virtualX - 95, 5)) grid[5][x].set(BG_CLOUD, "", ' ');
            }
        }
    }

    private static boolean isCloudY(int relativeX, int row) {
        // Shapes the cloud block
        if (row == 2 || row == 4) {
            return relativeX > 2 && relativeX < 14;
        }
        return relativeX > 0 && relativeX < 16;
    }

    private static void drawPipe(Pipe pipe) {
        for (int dx = 0; dx < pipe.width; dx++) {
            int screenX = pipe.x + dx;
            if (screenX < 0 || screenX >= WIDTH) continue;

            // Border column flags
            boolean isBorder = (dx == 0 || dx == pipe.width - 1);
            String pipeBg = isBorder ? BG_PIPE_DARK : BG_PIPE;

            for (int y = 0; y < GROUND_Y; y++) {
                // If it is outside the gap, draw the pipe body
                if (y < pipe.gapY || y >= pipe.gapY + pipe.gapSize) {
                    grid[y][screenX].set(pipeBg, "", ' ');
                }
            }
        }
    }

    private static String buildHeader() {
        StringBuilder sb = new StringBuilder();
        
        // Top border
        sb.append(FG_CYAN).append("╔");
        for (int i = 0; i < WIDTH - 2; i++) sb.append("═");
        sb.append("╗\n").append(ANSI_RESET);
        
        // Content line
        sb.append(FG_CYAN).append("║").append(ANSI_RESET);
        
        sb.append("  ").append(FG_GOLD).append(ANSI_BOLD).append("FLAPPY BIRD").append(ANSI_RESET)
          .append("        │  ")
          .append(FG_WHITE).append("SCORE: ").append(FG_GREEN).append(ANSI_BOLD).append(String.format("%03d", score)).append(ANSI_RESET)
          .append("  │  ")
          .append(FG_WHITE).append("HIGH: ").append(FG_GOLD).append(ANSI_BOLD).append(String.format("%03d", highScore)).append(ANSI_RESET)
          .append("  │  ")
          .append(FG_WHITE).append("SPEED: ").append(FG_CYAN).append("Lvl ").append(speedLevel).append(" ");
        
        // Speed meter
        sb.append(FG_GREEN);
        for (int i = 0; i < 5; i++) {
            if (i < speedLevel) sb.append("█");
            else sb.append("░");
        }
        sb.append(ANSI_RESET);
        
        // Remaining spaces padding (78 printable chars inside borders)
        sb.append("       ");
        sb.append(FG_CYAN).append("║\n").append(ANSI_RESET);
        
        // Bottom border
        sb.append(FG_CYAN).append("╚");
        for (int i = 0; i < WIDTH - 2; i++) sb.append("═");
        sb.append("╝\n").append(ANSI_RESET);
        
        return sb.toString();
    }

    private static void drawStartScreen() {
        int w = 40;
        int h = 7;
        int startX = (WIDTH - w) / 2;
        int startY = (HEIGHT - h) / 2 - 1;

        drawBox(startX, startY, w, h, BG_BANNER, FG_GOLD);
        drawText(startX + 9, startY + 1, "🏆 FLAPPY BIRD 🏆", BG_BANNER, FG_GOLD + ANSI_BOLD);
        drawText(startX + 4, startY + 3, "Press [SPACEBAR] to Flap/Start", BG_BANNER, FG_WHITE);
        drawText(startX + 5, startY + 4, "Controls are active now!", BG_BANNER, FG_CYAN);
        drawText(startX + 5, startY + 5, "Higher Score = Faster Game", BG_BANNER, FG_GRAY);
    }

    private static void drawGameOverScreen() {
        int w = 34;
        int h = 7;
        int startX = (WIDTH - w) / 2;
        int startY = (HEIGHT - h) / 2 - 1;

        drawBox(startX, startY, w, h, BG_BANNER, FG_RED);
        drawText(startX + 8, startY + 1, "💥 GAME OVER 💥", BG_BANNER, FG_RED + ANSI_BOLD);
        drawText(startX + 6, startY + 3, String.format("Score: %d   High Score: %d", score, highScore), BG_BANNER, FG_WHITE);
        drawText(startX + 5, startY + 4, "Press 'R' to Play Again", BG_BANNER, FG_GREEN);
        drawText(startX + 8, startY + 5, "Press 'Q' to Quit", BG_BANNER, FG_GRAY);
    }

    private static void drawBox(int startX, int startY, int w, int h, String bg, String fg) {
        // Top border
        grid[startY][startX].set(bg, fg, '┌');
        for (int x = startX + 1; x < startX + w - 1; x++) {
            grid[startY][x].set(bg, fg, '─');
        }
        grid[startY][startX + w - 1].set(bg, fg, '┐');

        // Middle rows
        for (int y = startY + 1; y < startY + h - 1; y++) {
            grid[y][startX].set(bg, fg, '│');
            for (int x = startX + 1; x < startX + w - 1; x++) {
                grid[y][x].set(bg, fg, ' ');
            }
            grid[y][startX + w - 1].set(bg, fg, '│');
        }

        // Bottom border
        grid[startY + h - 1][startX].set(bg, fg, '└');
        for (int x = startX + 1; x < startX + w - 1; x++) {
            grid[startY + h - 1][x].set(bg, fg, '─');
        }
        grid[startY + h - 1][startX + w - 1].set(bg, fg, '┘');
    }

    private static void drawText(int startX, int startY, String text, String bg, String fg) {
        for (int i = 0; i < text.length(); i++) {
            int x = startX + i;
            if (x >= 0 && x < WIDTH && startY >= 0 && startY < HEIGHT) {
                grid[startY][x].set(bg, fg, text.charAt(i));
            }
        }
    }

    private static void setupControllerWindow() {
        // Setup JDialog with null owner so it doesn't show in the taskbar
        controllerDialog = new JDialog((Frame) null, "Flappy Bird Controller", false);
        controllerDialog.setUndecorated(true);
        controllerDialog.setSize(1, 1);
        controllerDialog.setLocation(-100, -100); // Position offscreen to make it completely invisible

        controllerDialog.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                int key = e.getKeyCode();
                if (key == KeyEvent.VK_SPACE) {
                    shouldFlap = true;
                } else if (key == KeyEvent.VK_R) {
                    shouldReset = true;
                } else if (key == KeyEvent.VK_Q) {
                    shouldQuit = true;
                }
            }
        });

        // Maintain focus on the invisible listener dialog
        controllerDialog.addWindowFocusListener(new WindowFocusListener() {
            @Override
            public void windowGainedFocus(WindowEvent e) {}

            @Override
            public void windowLostFocus(WindowEvent e) {
                if (!shouldQuit && !gameOver && gameStarted) {
                    java.awt.EventQueue.invokeLater(() -> {
                        if (controllerDialog != null && controllerDialog.isVisible()) {
                            controllerDialog.requestFocus();
                        }
                    });
                }
            }
        });

        controllerDialog.setVisible(true);
        controllerDialog.requestFocus();
    }

    private static void loadHighScore() {
        try (BufferedReader reader = new BufferedReader(new FileReader(HIGH_SCORE_FILE))) {
            String line = reader.readLine();
            if (line != null) {
                highScore = Integer.parseInt(line.trim());
            }
        } catch (Exception e) {
            highScore = 0;
        }
    }

    private static void saveHighScore() {
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(HIGH_SCORE_FILE))) {
            writer.write(String.valueOf(highScore));
        } catch (Exception e) {
            // Ignore
        }
    }
}
