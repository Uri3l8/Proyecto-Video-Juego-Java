/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.underground.game;

/**
 *  aqui almacenamos una la pista independiente (jugador, trafico, fisicas del juego)
 * @author Capito
 */

import java.awt.image.BufferedImage;
import java.util.*;

public class Track {

  //  Config (datos del circuito) 
  public static final class Config {
    public final int VIRTUAL_W, VIRTUAL_H, ROAD_WIDTH, LANE_COUNT, carW, carH, laneTileH;
    public final Random rng;
    public BufferedImage[] trafficImgs; // opcional: sprites del tráfico

    public Config(int vw, int vh, int rw, int lanes, int cw, int ch, int laneTileH, Random rng) {
      this.VIRTUAL_W = vw; this.VIRTUAL_H = vh; this.ROAD_WIDTH = rw; this.LANE_COUNT = lanes;
      this.carW = cw; this.carH = ch; this.laneTileH = laneTileH; this.rng = rng;
    }
    public int roadLeft() { return (VIRTUAL_W - ROAD_WIDTH) / 2; }
    public int laneCenterX(int lane) {
      int laneW = ROAD_WIDTH / LANE_COUNT;
      return roadLeft() + laneW * lane + laneW / 2;
    }
    public int laneFromX(double x) {
      int laneW = ROAD_WIDTH / LANE_COUNT;
      int idx = (int) Math.floor((x - roadLeft()) / laneW);
      return Math.max(0, Math.min(LANE_COUNT - 1, idx));
    }
  }

  // Estrategias polimórficas (Strategy) 
  public interface Controller   { void actualizar(Track t, double dt); }          // humano / IA
  public interface SpawnStrategy{ void tick(Track t, double dt); }                // random, waves, etc.
  public interface SpeedModel   { double speed(Track t, boolean stunned, boolean invuln); }
  public interface DamageModel  { void onHit(Track t, long now); }

  // Snapshot para la vista 
  public static final class Snapshot {
    public final double x, y, laneScroll, distance;
    public final int vidas;
    public final boolean invuln;
    public final List<Enemigo> enemigos;
    public Snapshot(double x, double y, double laneScroll, double distance, int vidas, boolean invuln, List<Enemigo> enemigos) {
      this.x = x; this.y = y; this.laneScroll = laneScroll; this.distance = distance;
      this.vidas = vidas; this.invuln = invuln; this.enemigos = enemigos;
    }
  }

  // Constantes físicas 
  public static final long  INVULN_MS = 1600, STUN_MS = 500, HIT_COOLDOWN_MS = 400;
  public static final double PENALTY_SPEED = 0.95, LAT_ACCEL = 2100, LAT_FRICTION = 8.5, V_ACCEL = 460, V_DAMP = 8.0;

  // Estado 
  public final Config cfg;

  // Estrategias enchufables
  public Controller controller;
  public SpawnStrategy spawner;
  public SpeedModel speedModel;
  public DamageModel damageModel;

  // Lista de tráfico (NO final: para compartir/detach entre pistas)
  public List<Enemigo> enemigos = new ArrayList<>();

  // Flags IA y control lateral
  public boolean ai = false, aiChanging = false;
  public double aiTargetX = 0, aiCooldown = 0; public int aiTargetLane = -1;
  public double steerAxCtrl = 0; // salida del Controller IA

  // Auto del jugador de esta pista
  private BufferedImage carImg;
  public double x, y, vx, vy, steer = 260, distance = 0;
  public int vidas = 3;
  public long lastHitMs = 0, invulnUntilMs = 0, stunUntilMs = 0;
  public double baseSpeed = 240, laneScroll = 0;

  // Spawn configurable
  public double spawnCooldown = 0, spawnMin = 1.2, spawnMax = 2.4;
  public double baseY = 0, rearSpawnCd = 0, rearSpawnMin = 1.6, rearSpawnMax = 3.0;

  public boolean left = false, right = false, accel = false, brake = false;

  // límites verticales
  private int minY = 80, maxY;

  // ctor 
  public Track(Config cfg) {
    this.cfg = cfg;
    this.maxY = cfg.VIRTUAL_H - cfg.carH - 16;
  }

  //  API para Controller/IA 
  public int laneFromX(double x) { return cfg.laneFromX(x); }
  public int laneCenterX(int lane) { return cfg.laneCenterX(lane); }
  public int laneCount() { return cfg.LANE_COUNT; }
  public double getVx() { return vx; }
  public double getSteer() { return steer; }
  public double rand01() { return cfg.rng.nextDouble(); }

  // Modelo de enemigo 
  public static final class Enemigo {
    public double x, y;
    public int w = 60, h = 120;
    public int lane;
    public BufferedImage img;
    public boolean fromRear;
  }

  // Getters para render 
  public BufferedImage getCarImg() { return this.carImg; }
  public Config getCfg() { return this.cfg; }
  public int getCarW() { return cfg.carW; }
  public int getCarH() { return cfg.carH; }

  // Gestión de listas de enemigos 
  /** Limpia el tráfico de esta pista de forma segura. */
  public void clearEnemies() { if (this.enemigos != null) this.enemigos.clear(); }

  /** Comparte la MISMA lista de enemigos con otra pista (VS_CPU). */
  public void shareEnemiesWith(Track other) {
    if (other == null) return;
    this.enemigos = other.enemigos; // al no ser final, podemos vincular.
  }

  /** Crea una lista propia (rompe el vínculo con la compartida). */
  public void detachEnemies() {
    if (this.enemigos == null) this.enemigos = new ArrayList<>();
    else this.enemigos = new ArrayList<>(this.enemigos);
  }

  //  Reset 
  public void reset(double startX, int startY, BufferedImage img, double steerVal, int vidasMax) {
    clearEnemies();
    spawnCooldown = 0; laneScroll = 0; distance = 0; lastHitMs = 0;
    carImg = img; x = startX; y = startY; vy = 0; vx = 0;
    aiTargetLane = laneFromX(startX); aiTargetX = laneCenterX(aiTargetLane);
    aiChanging = false; aiCooldown = 0; baseY = startY; rearSpawnCd = 0;
    steer = steerVal; left = right = accel = brake = false; vidas = vidasMax;
  }

  // Update principal 
  public void update(double dt) {
    // 0) controlador (humano/IA) puede setear steerAxCtrl, flags, etc.
    steerAxCtrl = 0;
    if (controller != null) controller.actualizar(this, dt);

    long now = System.currentTimeMillis();
    boolean stunned = now < stunUntilMs;
    boolean invuln  = now < invulnUntilMs;

    // 1) velocidad del mundo (polimórfico)
    double speed = (speedModel != null) ? speedModel.speed(this, stunned, invuln)
                                        : defaultSpeed(stunned, invuln);
    speed = Math.max(60, speed);

    // 2) scroll de líneas
    laneScroll += speed * dt;
    if (laneScroll > cfg.laneTileH) laneScroll -= cfg.laneTileH;

    // 3) movimiento lateral
    double ax = ai ? steerAxCtrl : 0.0;
    if (!ai) {
      if (left)  ax -= LAT_ACCEL;
      if (right) ax += LAT_ACCEL;
    }
    ax -= LAT_FRICTION * vx;
    vx += ax * dt;
    x  += vx * dt;

    // límites X
    int leftB = cfg.roadLeft(), rightB = leftB + cfg.ROAD_WIDTH, halfCar = cfg.carW / 2;
    if (x < leftB + halfCar) { x = leftB + halfCar; vx = 0; }
    if (x > rightB - halfCar) { x = rightB - halfCar; vx = 0; }

    // 4) movimiento vertical (sin “resorte”)
    double ay = 0;
    if (accel) ay -= V_ACCEL;
    if (brake) ay += V_ACCEL;
    ay -= V_DAMP * vy;
    vy += ay * dt;
    y  += vy * dt;

    if (y < minY) { y = minY; if (vy < 0) vy = 0; }
    if (y > maxY) { y = maxY; if (vy > 0) vy = 0; }

    // 5) spawn (strategy)
    if (spawner != null) spawner.tick(this, dt);

    // 6) mover tráfico
    double rearSpeed = speed * 1.10;
    for (int i = enemigos.size() - 1; i >= 0; i--) {
      Enemigo e = enemigos.get(i);
      if (e.fromRear) {
        e.y -= rearSpeed * dt;
        if (e.y + e.h < -60) enemigos.remove(i);
      } else {
        e.y += speed * dt;
        if (e.y > cfg.VIRTUAL_H + 60) enemigos.remove(i);
      }
    }

    // 7) colisiones
    boolean canHit = (now - lastHitMs) > HIT_COOLDOWN_MS && (now >= invulnUntilMs);
    if (canHit) checkCollisions(now);

    // 8) score
    distance += speed * dt;
  }

  private double defaultSpeed(boolean stunned, boolean invuln) {
    return baseSpeed * (invuln ? PENALTY_SPEED : 1.0)
         + ((accel && !stunned) ? 110 : 0)
         - (brake ? 100 : 0);
  }

  private void checkCollisions(long now) {
    int px = (int) Math.round(x) - cfg.carW / 2;
    int py = (int) Math.round(y);
    java.awt.Rectangle pr = new java.awt.Rectangle(px, py, cfg.carW, cfg.carH);

    for (Enemigo e : enemigos) {
      java.awt.Rectangle er = new java.awt.Rectangle((int) Math.round(e.x), (int) Math.round(e.y), e.w, e.h);
      if (pr.intersects(er)) {
        if (damageModel != null) damageModel.onHit(this, now);
        else defaultDamage(now);
        break;
      }
    }
  }

  private void defaultDamage(long now) {
    lastHitMs     = now;
    invulnUntilMs = now + INVULN_MS;
    stunUntilMs   = now + STUN_MS;
    vidas = Math.max(0, vidas - 1);
    vy = Math.max(vy, 180);
    y  = Math.min(y + 18, maxY);
    vx *= -0.3;
    distance = Math.max(0, distance - 250);
  }

  //  Helpers IA
  public int nearestObstacleDistLocal(int lane, int refYTop) {
    int best = Integer.MAX_VALUE;
    for (Enemigo e : enemigos) {
      if (e.lane != lane) continue;
      int enemyBottom = (int) (e.y + e.h);
      if (enemyBottom <= refYTop) {
        int d = refYTop - enemyBottom;
        if (d < best) best = d;
      }
    }
    return (best == Integer.MAX_VALUE) ? -1 : best;
  }

  public int nearestObstacleBehindLocal(int lane, int refYTop) {
    int best = Integer.MAX_VALUE;
    int myBottom = refYTop + cfg.carH;
    for (Enemigo e : enemigos) {
      if (e.lane != lane) continue;
      int enemyTop = (int) e.y;
      if (enemyTop >= myBottom) {
        int d = enemyTop - myBottom;
        if (d < best) best = d;
      }
    }
    return (best == Integer.MAX_VALUE) ? -1 : best;
  }

  public boolean laneClearForSwap(int lane, int yTop) {
    final int front = 110, back = 55;
    int yBottom = yTop + cfg.carH;
    for (Enemigo e : enemigos) {
      if (e.lane != lane) continue;
      int et = (int) e.y, eb = et + e.h;
      boolean overlaps = !(eb < (yTop - back) || et > (yBottom + front));
      if (overlaps) return false;
    }
    return true;
  }

  public double estimateSpeedForAI() {
    long now = System.currentTimeMillis();
    boolean stunned = now < stunUntilMs;
    boolean invuln  = now < invulnUntilMs;
    return Math.max(60, defaultSpeed(stunned, invuln));
  }
  public double scoreLane(int lane, int refY, double speed, int currLane) {
    // Distancias a obstáculos delante/detrás en ese carril
    int ahead  = nearestObstacleDistLocal(lane, refY);
    if (ahead  < 0) ahead  = 10000; // si no hay, usa un valor grande

    int behind = nearestObstacleBehindLocal(lane, refY);
    if (behind < 0) behind = 10000;

    // Tiempo aproximado a contacto con lo de delante
    double ttc = ahead / Math.max(80.0, speed);

    // Puntaje: más hueco delante > detrás > tiempo a contacto
    double score = ahead * 1.0 + behind * 0.5 + ttc * 60.0;

    // Penaliza cambiar 2 carriles de golpe; bonifica quedarse si está bien
    score -= 150.0 * Math.abs(lane - currLane);
    if (lane == currLane) score += 30.0;

    return score;
}

  // Snapshot para la vista 
  public Snapshot snapshot() {
    return new Snapshot(
      x, y, laneScroll, distance, vidas,
      System.currentTimeMillis() < invulnUntilMs,
      Collections.unmodifiableList(enemigos)
    );
  }
}