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

public class ControlHumano implements Track.Controller {
    @Override public void actualizar(Track t, double dt) {
        // No hace nada: las flags (left/right/accel/brake) ya las pone GamePanel
    }
}

