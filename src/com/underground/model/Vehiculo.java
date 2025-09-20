/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.underground.model;

/**
 *
 * @author Capito
 */
public abstract class Vehiculo {
    public abstract String spritePath();
    public abstract double steer(); // sensibildad lateral
    public double accelBoost(){return 0;} // bonus vertical
    
}
