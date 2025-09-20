/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.underground.model;

/**
 *
 * @author Capito
 */
public class Sedan extends Vehiculo {
    @Override public String spritePath(){return "/com/underground/resources/sedan_azul.png";}
    @Override public double steer() {return 300;}

}
