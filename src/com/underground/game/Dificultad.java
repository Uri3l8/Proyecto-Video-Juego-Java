/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Enum.java to edit this template
 */
package com.underground.game;

/**
 *
 * @author Capito
 */
public enum Dificultad {
    Facil(1.25, 0.9, 0.9),
    Normal(1.00,1.0,1.0),
    Dificil(0.85,1.1,1.1);
    
    
    public final double playerSteerMul;
    public final double spawnRateMul; // <1 = mas spawns
    public final double cpuAggroMul;
    Dificultad(double playerSteerMul, double spawnRateMul, double cpuAggroMul){
        this.playerSteerMul = playerSteerMul;
        this.spawnRateMul = spawnRateMul;
        this.cpuAggroMul = cpuAggroMul;
    }
}
