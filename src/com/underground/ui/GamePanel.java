/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.underground.ui;

import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.image.BufferedImage;
import javax.swing.*;

import com.underground.game.Track;
import com.underground.game.spawn.RandomSpawn;

/**
 * @author Capito
 * Panel principal del juego. Renderiza 1 o 2 pistas (VS_CPU o PVP)
 */
public class GamePanel extends JPanel {

    // FPS y timer
    private static final int FPS = 60;
    private final Timer timer;
    private long lastNanos;

    // Dimensión lógica del mundo y carretera
    private static final int VIRTUAL_W = 480;
    private static final int VIRTUAL_H = 720;
    private static final int ROAD_WIDTH = 320;
    private static final int LANE_COUNT = 3;

    // Objetivo de carrera
    private static final double TARGET_DIST = 20_000;

    // Recursos visuales
    private BufferedImage bgBase;
    private BufferedImage laneTile;
    private int laneTileH = 60;
    private BufferedImage corazon;    // ícono de vida
    private BufferedImage playerImg;  // sprite P1
    private BufferedImage p2Img;      // sprite P2

    // Sprites de tráfico (se inyectan a Track.Config)
    private BufferedImage[] trafficImgs;

    // Random para configuración de pistas
    private final java.util.Random rng = new java.util.Random();

    // Dificultad
    private final double BASE_MIN_SPAWN = 1.2;
    private final double BASE_MAX_SPAWN = 2.4;
    private com.underground.game.Dificultad dificultad = com.underground.game.Dificultad.Normal;

    // Vehículos elegidos (P1/P2)
    private com.underground.model.Vehiculo p1Vehiculo =
            com.underground.model.VehiculoFactory.fromName("Deportivo");
    private com.underground.model.Vehiculo p2Vehiculo =
            com.underground.model.VehiculoFactory.fromName("Sedan");

    // Parámetros de coche (tamaño sprite)
    private final int carW = 80, carH = 128;

    // Partidas/vidas
    private int maxVidas = 4;

    // Estado general
    private boolean paused = false;
    private boolean isGameOver = false;
    private String endMessage= null;
    public Runnable onExitToMenu = null; 
    private long cuentaRegresiva = 0; // ms

    // Escalado (el render usa cálculo local, esto queda por si necesitas layout externo)
    private double viewportScale = 1.0;
    private int viewportX = 0, viewportY = 0;
    // área clickable del botón "Salir" en la pausa
    private java.awt.Rectangle pauseExitBounds = null;

    // Modo
    private enum Mode { VS_CPU, PVP }
    private Mode mode = Mode.VS_CPU;

    // Pistas
    private Track track1;
    private Track track2;

    // Steer por jugador (ajustado por dificultad)
    private double p1Steer = 260, p2Steer = 240;

    // --- API pública mínima para UI ---

    public GamePanel() {
        setPreferredSize(new Dimension(480, 720));
        setBackground(new Color(18, 18, 18));
        setDoubleBuffered(true);
        setFocusable(true);

        timer = new Timer(1000 / FPS, (ActionEvent e) -> onTick());
        lastNanos = System.nanoTime();

        setupKeyBindings();

       // Zona clicable del botón en pausa (se rellena al dibujar)
addMouseListener(new java.awt.event.MouseAdapter() {
    @Override public void mouseClicked(java.awt.event.MouseEvent e) {
        if (paused && cuentaRegresiva == 0 && pauseExitBounds != null && pauseExitBounds.contains(e.getPoint())) {
            stop();
            if (onExitToMenu != null) onExitToMenu.run();
        }
    }
});

        // El layout actual no hace nada, pero lo dejamos para no romper llamadas existentes
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentShown(java.awt.event.ComponentEvent e)  { updateViewport(); layoutScene(); }
            @Override public void componentResized(java.awt.event.ComponentEvent e){ updateViewport(); layoutScene(); }
        });
    }
    

    public void setModePvp()   { mode = Mode.PVP;   }
    public void setModeVsCpu() { mode = Mode.VS_CPU;}
    public void setDificultad(com.underground.game.Dificultad d) { if (d != null) dificultad = d; }
    public void setMaxVidas(int n) { maxVidas = Math.max(1, n); }

    public void setPlayer1Vehiculo(String name) {
        p1Vehiculo = com.underground.model.VehiculoFactory.fromName(name);
        applyVehiculo(1, p1Vehiculo);
    }
    public void setPlayer2Vehiculo(String name) {
        p2Vehiculo = com.underground.model.VehiculoFactory.fromName(name);
        applyVehiculo(2, p2Vehiculo);
    }

    public void togglePause() {
        if (cuentaRegresiva > 0 || isGameOver) return; // durante el conteo no se pausa
        paused = !paused;
        repaint();
    }

    public void start() {
        loadStageAssets();
        loadTrafficSprites();
        loadSprites();

        // Ajuste por dificultad
        double spawnMul = dificultad.spawnRateMul;
        double steerMul = dificultad.playerSteerMul;
        p1Steer = p1Vehiculo.steer() * steerMul;
        p2Steer = p2Vehiculo.steer() * steerMul;

        // Config para ambas pistas (idéntica; cada Track toma su snapshot de estado)
        Track.Config cfg = new Track.Config(
                VIRTUAL_W, VIRTUAL_H, ROAD_WIDTH, LANE_COUNT, carW, carH, laneTileH, rng
        );
        cfg.trafficImgs = trafficImgs; // inyección de atlas de tráfico

        // Instanciar pistas
        track1 = new Track(cfg);
        track2 = new Track(cfg);

        // Frecuencia de spawn por dificultad
        track1.spawnMin = BASE_MIN_SPAWN * spawnMul;
        track1.spawnMax = BASE_MAX_SPAWN * spawnMul;
        track2.spawnMin = BASE_MIN_SPAWN * spawnMul;
        track2.spawnMax = BASE_MAX_SPAWN * spawnMul;

        // Controladores (humano/IA)
        track1.controller = new com.underground.control.ControlHumano();
        track2.controller = (mode == Mode.VS_CPU)
                ? new com.underground.control.ControlIA()
                : new com.underground.control.ControlHumano();

        // Estrategia de spawn
        track1.spawner = new RandomSpawn();
        if (mode == Mode.PVP) {
            // Cada uno con su tráfico independiente
            track2.spawner = new RandomSpawn();
        } else {
            // VS CPU: comparten tráfico para que el "ghost" viva lo mismo que P1
            track2.shareEnemiesWith(track1);
            track2.spawner = null; // el 2 no spawnea
        }

        // Flag IA del oponente
        track2.ai = (mode == Mode.VS_CPU);

        // Reset de posiciones e imágenes
        track1.reset(VIRTUAL_W / 2.0, VIRTUAL_H - 140, playerImg, p1Steer, maxVidas);
        track2.reset(VIRTUAL_W / 2.0, VIRTUAL_H - 140, (p2Img != null ? p2Img : playerImg), p2Steer, maxVidas);

        // Arranque
        lastNanos = System.nanoTime();
        timer.start();
        requestFocusInWindow();
        startcuentaRegresiva(3000);
    }

    public void stop() { timer.stop(); }

    // --- Internos ---

    private void applyVehiculo(int player, com.underground.model.Vehiculo v) {
        BufferedImage img = loadImg(v.spritePath());
        double steer = v.steer();
        if (player == 1) { playerImg = img; p1Steer = steer; }
        else             { p2Img    = img; p2Steer = steer; }
    }

    private void startcuentaRegresiva(int ms) {
        cuentaRegresiva = Math.max(0, ms);
        paused = false;
        requestFocusInWindow();
    }

    private double computeDtAndClamp() {
        long now = System.nanoTime();
        double dt = (now - lastNanos) / 1_000_000_000.0;
        lastNanos = now;
        if (dt > 0.05) dt = 0.05; // clamp para evitar saltos grandes
        if (dt < 0) dt = 0;
        return dt;
    }

    private void layoutScene() {
        // vacío a propósito: la nueva lógica vive en Track
    }

    private void loadStageAssets() {
        if (bgBase != null && laneTile != null) return;
        try {
            bgBase = javax.imageio.ImageIO.read(
                    getClass().getResource("/com/underground/resources/bg_road_traficracer_colors.png"));
            laneTile = javax.imageio.ImageIO.read(
                    getClass().getResource("/com/underground/resources/lanes_tile_60.png"));
            if (laneTile != null) laneTileH = laneTile.getHeight();
        } catch (Exception ex) {
            ex.printStackTrace();
            bgBase = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
            laneTile = new BufferedImage(10, 60, BufferedImage.TYPE_INT_ARGB);
        }
    }

    private void loadTrafficSprites() {
        if (trafficImgs != null) return;
        trafficImgs = new BufferedImage[]{
                loadImg("/com/underground/resources/car_sedan_blue.png"),
                loadImg("/com/underground/resources/car_sport_yellow.png"),
                loadImg("/com/underground/resources/car_police_blackwhite.png"),
                loadImg("/com/underground/resources/car_van_green.png"),
                loadImg("/com/underground/resources/car_truck_orange.png")
        };
    }

    private BufferedImage loadImg(String path) {
        try (var in = getClass().getResourceAsStream(path)) {
            if (in == null) throw new IllegalArgumentException("No existe: " + path);
            return javax.imageio.ImageIO.read(in);
        } catch (Exception e) {
            e.printStackTrace();
            return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        }
    }

    private void loadSprites() {
        if (corazon == null) {
            try (var in = getClass().getResourceAsStream("/com/underground/resources/heart_full.png")) {
                if (in == null) throw new IllegalArgumentException("NO se encontró heart_full");
                corazon = javax.imageio.ImageIO.read(in);
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        }

        // P1 default
        if (playerImg == null) {
            try (var in = getClass().getResourceAsStream("/com/underground/resources/car_player_red.png")) {
                if (in == null) throw new IllegalStateException("Recurso no encontrado");
                playerImg = javax.imageio.ImageIO.read(in);
            } catch (Exception ex) {
                ex.printStackTrace();
                playerImg = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
            }
        }

        // P2 default
        if (p2Img == null) {
            try (var in = getClass().getResourceAsStream("/com/underground/resources/car_sedan_blue.png")) {
                if (in != null) p2Img = javax.imageio.ImageIO.read(in);
            } catch (Exception ignored) {}
        }
    }

    private void onTick() {
        double dt = computeDtAndClamp();

        if (paused) { // pausa: solo repinta overlays
            repaint();
            return;
        }

        if (cuentaRegresiva > 0) { // cuenta regresiva congela la simulación
            cuentaRegresiva -= (long) (dt * 1000.0);
            if (cuentaRegresiva < 0) cuentaRegresiva = 0;
            repaint();
            return;
        }
        if(isGameOver){
            repaint();
            return;
        }
        updateGame(dt);
        repaint();
    }

    private void updateGame(double dt) {
        // asegurar flag IA
        track2.ai = (mode == Mode.VS_CPU);

        // cada pista se actualiza internamente (incluye spawner si aplica)
        track1.update(dt);
        track2.update(dt);

        // condiciones de fin usando snapshot (no tocamos estado interno)
        Track.Snapshot p1 = track1.snapshot();
        Track.Snapshot p2 = track2.snapshot();

        boolean p1Lose = p1.vidas <=0;
        boolean p2Lose = p2.vidas <=0;
        boolean p1Goal = p1.distance >= TARGET_DIST;
        boolean p2Goal = p2.distance >= TARGET_DIST;
        if((p1Goal && p2Goal) || (p1Lose && p2Lose)){
            endGame("¡EMPATE!");
            return; 
        }
        if(p1Lose){
            endGame(mode == Mode.PVP? "¡GAME OVER! Gano jugador 2" : "¡GAME OVER! Gano la CPU");
            return;
        }
        if(p2Lose){
            endGame("¡Game Over! Gano jugador 1");
            return ;
        }
        if(p1Goal){
            endGame("¡Meta! Gano jugador 1");
            return;
        }
        if(p2Goal){
            endGame(mode == Mode.PVP? "¡META! Gano jugador 2" : "¡Meta! Gano la CPU");
            return;
        }
    }

    private void endGame(String message) {
        if (isGameOver) return;
        isGameOver = true;
        endMessage = message;
        timer.stop();
        repaint();
            
    }

    private void resetRound() {
        // limpiar tráfico sin violar encapsulamiento
        if (track1 != null) track1.clearEnemies();
        if (track2 != null) track2.clearEnemies();

        // reset posiciones/vidas
        track1.reset(VIRTUAL_W / 2.0, VIRTUAL_H - 140, playerImg, p1Steer, maxVidas);
        track2.reset(VIRTUAL_W / 2.0, VIRTUAL_H - 140, (p2Img != null ? p2Img : playerImg), p2Steer, maxVidas);

        // wiring según modo
        if (mode == Mode.VS_CPU) {
            track2.shareEnemiesWith(track1);
            track2.spawner = null;
            track2.ai = true;
        } else {
            track2.detachEnemies();
            if (track2.spawner == null) track2.spawner = new RandomSpawn();
            track2.ai = false;
        }

        isGameOver = false;
        paused = false;
        lastNanos = System.nanoTime();
        requestFocusInWindow();
        startcuentaRegresiva(3000);
        endMessage = null;
    }

    private int roadLeft() {
        return (VIRTUAL_W - ROAD_WIDTH) / 2;
    }

    private int laneCenterX(int laneIndex) {
        int left = roadLeft();
        int laneW = ROAD_WIDTH / LANE_COUNT;
        return left + laneW * laneIndex + laneW / 2;
    }

    // Útil si en algún momento necesitas convertir x->carril desde fuera de Track
    public int laneFromX(double worldX) {
        int left = roadLeft();
        int laneW = ROAD_WIDTH / LANE_COUNT;
        int idx = (int) Math.floor((worldX - left) / laneW);
        return Math.max(0, Math.min(LANE_COUNT - 1, idx));
    }

    private void updateViewport() {
        int w = getWidth(), h = getHeight();
        if (mode == Mode.PVP) {
            double sxSide = (w / 2.0) / VIRTUAL_W;
            double syFull = h / (double) VIRTUAL_H;
            viewportScale = Math.min(sxSide, syFull);

            int contentW = (int) Math.round(VIRTUAL_W * viewportScale * 2);
            int contentH = (int) Math.round(VIRTUAL_H * viewportScale);
            viewportX = (w - contentW) / 2;
            viewportY = (h - contentH) / 2;
        } else {
            double sx = w / (double) VIRTUAL_W;
            double sy = h / (double) VIRTUAL_H;
            viewportScale = Math.min(sx, sy);
            viewportX = (int) ((w - VIRTUAL_W * viewportScale) / 2);
            viewportY = (int) ((h - VIRTUAL_H * viewportScale) / 2);
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = getWidth(), h = getHeight();

        if (mode == Mode.PVP) {
            // dos vistas lado a lado
            double s = Math.min(h / (double) VIRTUAL_H, w / (double) (2 * VIRTUAL_W));
            int drawW = (int) Math.round(2 * VIRTUAL_W * s);
            int drawH = (int) Math.round(VIRTUAL_H * s);
            int ox = (w - drawW) / 2;
            int oy = (h - drawH) / 2;
            int halfW = (int) Math.round(VIRTUAL_W * s);

            Shape old = g2.getClip();

            // LEFT = pista 1
            g2.setClip(ox, oy, halfW, drawH);
            renderTrack(g2, track1, ox, oy, s, 0, VIRTUAL_H);

            // RIGHT = pista 2
            g2.setClip(ox + halfW, oy, halfW, drawH);
            renderTrack(g2, track2, ox + halfW, oy, s, 0, VIRTUAL_H);

            g2.setClip(old);
        } else {
            // una sola vista centrada
            double s = Math.min(w / (double) VIRTUAL_W, h / (double) VIRTUAL_H);
            int ox = (int) Math.round((w - VIRTUAL_W * s) / 2.0);
            int oy = (int) Math.round((h - VIRTUAL_H * s) / 2.0);
            renderTrack(g2, track1, ox, oy, s, 0, VIRTUAL_H);
            renderGhostOpponent(g2, track2, ox, oy, s); // ghost semitransparente
            drawHudOverlayVsCpu(g2, ox, oy, s);
        }

        drawOverlays(g2);
        g2.dispose();
    }

    // Ghost: usa snapshot del oponente para dibujarlo translúcido
    private void renderGhostOpponent(Graphics2D g2, Track opp, double ox, double oy, double s) {
        Graphics2D g = (Graphics2D) g2.create();
        g.translate(ox, oy);
        g.scale(s, s);

        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.35f));

        Track.Snapshot ghost = opp.snapshot();
        BufferedImage img = (p2Img != null) ? p2Img : opp.getCarImg();

        if (img != null) {
            java.awt.geom.AffineTransform tx =
                    java.awt.geom.AffineTransform.getTranslateInstance(
                            ghost.x - opp.cfg.carW / 2.0,
                            ghost.y - 24.0
                    );
            g.drawImage(img, tx, null);
        }

        g.setComposite(old);
        g.dispose();
    }

    // Render de una pista usando Snapshot (no se toca estado interno)
    private void renderTrack(Graphics2D g2, Track t, int vpX, int vpY, double scale, int viewY0, int viewH) {
        Track.Snapshot snap = t.snapshot();

        Graphics2D g = (Graphics2D) g2.create();
        g.translate(vpX, vpY);
        g.scale(scale, scale);

        // 1) Fondo
        if (bgBase != null) g.drawImage(bgBase, 0, 0, VIRTUAL_W, VIRTUAL_H, null);

        // 2) Líneas de carril animadas
        if (laneTile != null) {
            int offset = (int) (snap.laneScroll % laneTileH);
            for (int y = -offset; y < VIRTUAL_H; y += laneTileH) {
                g.drawImage(laneTile, 0, y, VIRTUAL_W, y + laneTileH, 0, 0, laneTile.getWidth(), laneTileH, null);
            }
        }

        // 3) Tráfico
        for (com.underground.game.Track.Enemigo e : snap.enemigos) {
            g.drawImage(e.img, (int) Math.round(e.x), (int) Math.round(e.y), e.w, e.h, null);
        }

        // 4) Coche local (parpadeo si invulnerable)
        int px = (int) Math.round(snap.x) - t.cfg.carW / 2;
        int py = (int) Math.round(snap.y);

        long now = System.currentTimeMillis();
        boolean flash = snap.invuln && ((now / 120) % 2 == 0);
        if (!flash) {
            g.drawImage(t.getCarImg(), px, py, t.cfg.carW, t.cfg.carH, null);
        } else {
            Composite old = g.getComposite();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.35f));
            g.drawImage(t.getCarImg(), px, py, t.cfg.carW, t.cfg.carH, null);
            g.setComposite(old);
        }

        // 5) HUD local de la pista
        g.setFont(getFont().deriveFont(Font.BOLD, 14f));
        g.setColor(Color.WHITE);
        g.drawString("UNDERGROUND - Escenario 1", 12, 20);
        g.drawString("Distancia: " + (int) (snap.distance / 10), 12, 40);

        if (corazon != null) {
            int size = 22, gap = 6, x = VIRTUAL_W - 12 - size, y = 12;
            for (int i = 0; i < snap.vidas; i++) {
                g.drawImage(corazon, x - i * (size + gap), y, size, size, null);
            }
        }

        // Barra de progreso local
        double prog = Math.min(1.0, snap.distance / TARGET_DIST);
        int barW = VIRTUAL_W - 24, barH = 10, bx = 12, by = 74;
        g.setColor(new Color(255, 255, 255, 120));
        g.drawRect(bx, by, barW, barH);
        g.setColor(new Color(255, 80, 80, 200));
        g.fillRect(bx + 1, by + 1, (int) ((barW - 1) * prog), barH - 1);

        g.dispose();
    }

    // HUD extra cuando es VS_CPU
    private void drawHudOverlayVsCpu(Graphics2D g2, int ox, int oy, double scale) {
        Track.Snapshot cpu = track2.snapshot();

        Graphics2D g = (Graphics2D) g2.create();
        g.translate(ox, oy);
        g.scale(scale, scale);

        g.setFont(getFont().deriveFont(Font.BOLD, 12f));
        g.setColor(Color.WHITE);
        g.drawString("CPU Dist: " + (int) (cpu.distance / 10), 12, 96);
        double progCpu = Math.min(1.0, cpu.distance / TARGET_DIST);
        int bw = (int)(VIRTUAL_W * 0.4), bh = 6, bx = 12, by = 110;
        g.setColor(new Color(255,255,255,120)); g.drawRect(bx,by,bw,bh);
        g.setColor(new Color(120,180,255,210)); g.fillRect(bx+1,by+1,(int)((bw-1)*progCpu),bh-1);


        if (corazon != null) {
            int size = 16, gap = 4, x = 12, y = 12;
            for (int i = 0; i < cpu.vidas; i++) {
                g.drawImage(corazon, x + i * (size + gap), y, size, size, null);
            }
        }
        g.dispose();
    }

// Overlays generales (fin / countdown / pausa)
private void drawOverlays(Graphics2D g2) {
    // 1) FIN
    if (isGameOver) {
        g2.setColor(new Color(0, 0, 0, 180));
        g2.fillRect(0, 0, getWidth(), getHeight());

        g2.setFont(getFont().deriveFont(Font.BOLD, 36f));
        String title = (endMessage != null ? endMessage : "Fin");
        FontMetrics fm = g2.getFontMetrics();
        int tx = (getWidth() - fm.stringWidth(title)) / 2;
        int ty = getHeight() / 2 - 20;
        g2.setColor(Color.WHITE);
        g2.drawString(title, tx, ty);

        g2.setFont(getFont().deriveFont(Font.PLAIN, 16f));
        String hint = "ENTER = Reiniciar   |   ESC = Menú";
        int hx = (getWidth() - g2.getFontMetrics().stringWidth(hint)) / 2;
        int hy = ty + 40;
        g2.drawString(hint, hx, hy);

        pauseExitBounds = null; // no hay botón en fin
        return;
    }

    // 2) COUNTDOWN
    if (cuentaRegresiva > 0) {
        g2.setColor(new Color(0, 0, 0, 120));
        g2.fillRect(0, 0, getWidth(), getHeight());
        g2.setFont(getFont().deriveFont(Font.BOLD, 64f));
        String t = String.valueOf(1 + (cuentaRegresiva / 1000));
        FontMetrics fm = g2.getFontMetrics();
        int tx = (getWidth() - fm.stringWidth(t)) / 2;
        int ty = (getHeight() + fm.getAscent()) / 2 - 20;
        g2.setColor(new Color(255, 255, 255, 230));
        g2.drawString(t, tx, ty);

        pauseExitBounds = null;
        return;
    }

    // 3) PAUSA (+ botón Salir)
    if (paused) {
        g2.setColor(new Color(0, 0, 0, 140));
        g2.fillRect(0, 0, getWidth(), getHeight());

        g2.setFont(getFont().deriveFont(Font.BOLD, 36f));
        String p = "PAUSA";
        FontMetrics fm = g2.getFontMetrics();
        int tx = (getWidth() - fm.stringWidth(p)) / 2;
        int ty = (getHeight() + fm.getAscent()) / 2;
        g2.setColor(Color.WHITE);
        g2.drawString(p, tx, ty);

        // Botón [ Salir ]
        String label = "[ Salir ]";
        Font fBtn = getFont().deriveFont(Font.PLAIN, 18f);
        g2.setFont(fBtn);
        FontMetrics fm2 = g2.getFontMetrics();
        int bx = (getWidth() - fm2.stringWidth(label)) / 2;
        int by = ty + 60;
        g2.setColor(Color.LIGHT_GRAY);
        g2.drawString(label, bx, by);

        // hitbox para el mouse
        pauseExitBounds = new Rectangle(bx, by - fm2.getAscent(),
                                        fm2.stringWidth(label), fm2.getHeight());
        return;
    }

    // 4) Sin overlays
    pauseExitBounds = null;
}
    // Key bindings: mutan flags del Track (polimorfismo vía Controlador si quieres)
    private void setupKeyBindings() {
        int cond = WHEN_IN_FOCUSED_WINDOW;
        InputMap im = getInputMap(cond);
        ActionMap am = getActionMap();
        // ENTER = reiniciar si hay overlay de fin
        im.put(KeyStroke.getKeyStroke("ENTER"), "end_restart");
        am.put("end_restart", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                if (!isGameOver) return;  // solo funciona en overlay
                resetRound();
                timer.start();
            }
            
        });

        // ESC = Pausa u overlay->Menú
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0, false), "pause_or_menu");
        am.put("pause_or_menu", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                if (isGameOver) {
                    stop();
                    if (onExitToMenu != null) onExitToMenu.run();
                } else {
                    togglePause();
                }
            }
        });

        // ==== P1 (flechas) ====
        im.put(KeyStroke.getKeyStroke("pressed LEFT"),  "left_on");
        im.put(KeyStroke.getKeyStroke("released LEFT"), "left_off");
        im.put(KeyStroke.getKeyStroke("pressed RIGHT"), "right_on");
        im.put(KeyStroke.getKeyStroke("released RIGHT"),"right_off");
        im.put(KeyStroke.getKeyStroke("pressed UP"),    "acc_on");
        im.put(KeyStroke.getKeyStroke("released UP"),   "acc_off");
        im.put(KeyStroke.getKeyStroke("pressed DOWN"),  "brake_on");
        im.put(KeyStroke.getKeyStroke("released DOWN"), "brake_off");

        am.put("left_on",   new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track1!=null) track1.left  = true; }});
        am.put("left_off",  new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track1!=null) track1.left  = false; }});
        am.put("right_on",  new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track1!=null) track1.right = true; }});
        am.put("right_off", new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track1!=null) track1.right = false; }});
        am.put("acc_on",    new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track1!=null) track1.accel = true; }});
        am.put("acc_off",   new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track1!=null) track1.accel = false; }});
        am.put("brake_on",  new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track1!=null) track1.brake = true; }});
        am.put("brake_off", new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track1!=null) track1.brake = false; }});

        // ==== P2 (WASD) ====
        im.put(KeyStroke.getKeyStroke("pressed A"),  "p2_left_on");
        im.put(KeyStroke.getKeyStroke("released A"), "p2_left_off");
        im.put(KeyStroke.getKeyStroke("pressed D"),  "p2_right_on");
        im.put(KeyStroke.getKeyStroke("released D"), "p2_right_off");
        im.put(KeyStroke.getKeyStroke("pressed W"),  "p2_acc_on");
        im.put(KeyStroke.getKeyStroke("released W"), "p2_acc_off");
        im.put(KeyStroke.getKeyStroke("pressed S"),  "p2_brake_on");
        im.put(KeyStroke.getKeyStroke("released S"), "p2_brake_off");

        am.put("p2_left_on",  new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track2!=null) track2.left  = true; }});
        am.put("p2_left_off", new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track2!=null) track2.left  = false; }});
        am.put("p2_right_on", new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track2!=null) track2.right = true; }});
        am.put("p2_right_off",new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track2!=null) track2.right = false; }});
        am.put("p2_acc_on",   new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track2!=null) track2.accel = true; }});
        am.put("p2_acc_off",  new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track2!=null) track2.accel = false; }});
        am.put("p2_brake_on", new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track2!=null) track2.brake = true; }});
        am.put("p2_brake_off",new AbstractAction(){ public void actionPerformed(ActionEvent e){ if (track2!=null) track2.brake = false; }});
    }
}

