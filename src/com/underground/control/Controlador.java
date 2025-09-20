/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Interface.java to edit this template
 */
package com.underground.control;
import com.underground.game.Track;
/**
 *
 * @author Capito
 */
public interface Controlador {
    void actualizar(Track t, double dt); //devide flags t.left/right/accel/breake
}
