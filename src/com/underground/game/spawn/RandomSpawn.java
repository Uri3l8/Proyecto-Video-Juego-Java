/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.underground.game.spawn;
import com.underground.game.Track;
/**
 *
 * @author Capito
 */
public class RandomSpawn implements Track.SpawnStrategy {
  @Override public void tick(Track t, double dt) {
    t.spawnCooldown -= dt;
    t.rearSpawnCd   -= dt;
    if (t.cfg.trafficImgs == null) return;

    // Arriba (normal)
    if (t.spawnCooldown <= 0) {
      int lane = t.cfg.rng.nextInt(t.cfg.LANE_COUNT);
      for (Track.Enemigo e : t.enemigos) {
        if (e.lane == lane && e.y < 100) { lane = (lane + 1) % t.cfg.LANE_COUNT; break; }
      }
      Track.Enemigo n = new Track.Enemigo();
      n.img  = t.cfg.trafficImgs[t.cfg.rng.nextInt(t.cfg.trafficImgs.length)];
      n.lane = lane;
      int cx = t.laneCenterX(lane);
      n.x = cx - n.w/2.0;
      n.y = -n.h - 10;
      n.fromRear = false;
      t.enemigos.add(n);

      double base = t.spawnMin + t.cfg.rng.nextDouble() * (t.spawnMax - t.spawnMin);
      t.spawnCooldown = t.accel ? base * 0.95 : base;
    }

    // Abajo (desde atrás) con cooldown
    boolean muyAbajo = (t.y > t.baseY + 24);
    if ((t.brake || t.vy > 80 || muyAbajo) && t.rearSpawnCd <= 0) {
      Track.Enemigo r = new Track.Enemigo();
      r.img = t.cfg.trafficImgs[t.cfg.rng.nextInt(t.cfg.trafficImgs.length)];
      int laneHere = t.laneFromX(t.x);
      int lane = (t.cfg.rng.nextDouble() < 0.7) ? laneHere
               : Math.max(0, Math.min(t.cfg.LANE_COUNT-1, laneHere + (t.cfg.rng.nextBoolean() ? 1 : -1)));
      r.lane = lane;
      int cx = t.laneCenterX(lane);
      r.x = cx - r.w/2.0;
      r.y = t.cfg.VIRTUAL_H + r.h + 10;
      r.fromRear = true;
      t.enemigos.add(r);

      t.rearSpawnCd = t.rearSpawnMin + t.cfg.rng.nextDouble() * (t.rearSpawnMax - t.rearSpawnMin);
    }
  }
}
