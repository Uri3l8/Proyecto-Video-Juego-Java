/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.underground.model;

/**
 *
 * @author Capito
 */
public final class VehiculoFactory {
    private VehiculoFactory(){}
    public static Vehiculo fromName(String n){
        if(n == null) n ="";
        return switch (n.trim()){
            case "Deportivo" -> new Deportivo();
            case "Sedan" -> new Sedan();
            case "Camioneta" -> new Camioneta();
            case "Moto" -> new Moto();
            default -> new Sedan();
                    };
    }
   
}
