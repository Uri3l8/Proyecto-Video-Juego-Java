/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.underground.control;

import com.underground.game.Track;
/**
 *
 * @author Capito
 */
public class ControlIA implements Track.Controller {
    @Override public void actualizar(Track t, double dt) {
        if (!t.ai) return;

        long now = System.currentTimeMillis();
        boolean stunned = now < t.stunUntilMs;
        if (stunned) { t.accel = false; t.brake = false; }

        //  1) Mantener altura (sin irse al tope superior) 
        // Objetivo: quedarse cerca de la y con la que inició (baseY).
        final int yTarget = (int)Math.round(t.baseY);
        final int dead    = 8; // zona muerta para no oscilar
        if (!stunned) {
            double err = yTarget - t.y; // + => estamos abajo; - => estamos arriba
            if (err > dead) {           // demasiado abajo -> subir un poco
                t.accel = true; 
                t.brake = false;
            } else if (err < -dead) {   // demasiado arriba -> bajar un poco
                t.accel = false; 
                t.brake = true;
            } else {
                t.accel = false; 
                t.brake = false;
            }
        }

        // 2) Mirada y evaluación de carriles 
        t.aiCooldown = Math.max(0, t.aiCooldown - dt);

        int currLane = t.laneFromX(t.x);
        int yRef     = (int)Math.round(t.y);

        double speed = t.estimateSpeedForAI();
        int look = (int)Math.max(140, Math.min(360, 120 + 0.6 * speed));

        int aheadCurr = t.nearestObstacleDistLocal(currLane, yRef);
        boolean danger = (aheadCurr >= 0 && aheadCurr < look);

        double keepScore = t.scoreLane(currLane, yRef, speed, currLane);
        int bestLane = currLane;
        double bestScore = keepScore;

        for (int l = 0; l < t.laneCount(); l++) {
            if (l == currLane) continue;
            if (!t.laneClearForSwap(l, yRef)) continue;
            double sc = t.scoreLane(l, yRef, speed, currLane);
            if (sc > bestScore) { bestScore = sc; bestLane = l; }
        }

        double delta = bestScore - keepScore;
        double need  = danger ? 25.0 : 160.0;

        if (t.aiCooldown == 0 && bestLane != currLane && delta > need) {
            t.aiTargetLane = bestLane;
            t.aiTargetX    = t.laneCenterX(t.aiTargetLane);
            t.aiChanging   = true;
            t.aiCooldown   = danger ? 0.35 : 0.55;
        } else if (!t.aiChanging) {
            t.aiTargetLane = currLane;
            t.aiTargetX    = t.laneCenterX(t.aiTargetLane);
        }

        if (t.aiChanging && Math.abs(t.x - t.aiTargetX) < 4.0 && Math.abs(t.getVx()) < 15.0) {
            t.aiChanging = false;
            t.aiCooldown = 0.25;
        }

        // 3) Control lateral continuo (PD sencillo) 
        double vMax = t.getSteer() * 1.15;
        double kPos = danger ? 22.0 : 14.0;
        double kVel = 12.0;

        double bias = (t.rand01() * 0.4 - 0.2) * 6.0; // un pelín de aleatorio
        double vDesired = Math.max(-vMax, Math.min(vMax, ((t.aiTargetX + bias) - t.x) * kPos));

        t.steerAxCtrl = Math.max(-Track.LAT_ACCEL,
                          Math.min( Track.LAT_ACCEL, (vDesired - t.getVx()) * kVel));

        // 4) Freno de emergencia si hay coche muy cerca delante 
        if (danger && t.aiTargetLane == currLane && aheadCurr < 120) {
            t.brake = true;  
            t.accel = false;
        }
    }
}