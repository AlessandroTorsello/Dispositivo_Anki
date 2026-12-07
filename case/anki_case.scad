// =====================================================================
//  Dispositivo Anki - scocca parametrica (OpenSCAD 2021.01+)
//
//  Forma ispirata a un metronomo tascabile: schermo e-ink 3.7" che occupa
//  quasi tutto il frontale, striscia di tasti sotto:
//    A (grande, sinistra) - SU / MENU / GIU (piccoli, centro) - B (grande, destra)
//
//  part = "front" | "lid" | "btn_main" | "btn_up" | "btn_menu" | "btn_down"
//         | "assembly" | "exploded" | "section" | "plate"
//  Esempio: openscad -D 'part="front"' -o stl/front.stl anki_case.scad
//
//  Riferimento globale:
//    X = larghezza. ATTENZIONE: guardando lo schermo (da -Z) la X cresce
//        verso SINISTRA. Quindi A (sinistra per l'utente) ha X grande.
//    Y = altezza   (tasti in basso, USB-C e interruttore in alto)
//    Z = spessore  (z = 0 faccia frontale, z = T retro)
//    (0,0) = angolo interno in basso a sinistra della cavita'.
//  Misure in mm. [VERIFICARE] = stima da controllare sul pezzo reale.
// =====================================================================

part = "assembly";

/* ---------------- Stampa / tolleranze ---------------- */
clr      = 0.30;   // gioco generico pezzo-pezzo
wall     = 2.0;    // pareti laterali
face_t   = 1.6;    // piastra frontale
lid_t    = 1.6;    // coperchio
corner_r = 5.0;    // raggio angoli in pianta
edge_ch  = 0.8;    // smusso spigolo frontale

/* ---------------- Display e-ink ---------------- */
// GoodDisplay GDEY037T03 (3.7", 416x240), pannello nudo usato in orizzontale
panel        = [92.99, 53.0];
panel_t      = 1.2;            // 1.0 nominale + margine [VERIFICARE]
active       = [81.54, 47.04];
active_off   = [0, 0];         // centro area attiva - centro pannello [VERIFICARE sul datasheet]
win_margin   = 0.8;            // la finestra sborda di tanto oltre l'area attiva
fpc_bend     = 2.5;            // spazio a destra per piegare il flat dietro al pannello
panel_gap    = 0.5;            // spazio dietro al pannello (nastro/schiuma)
// adattatore DESPI-C02 (dietro al pannello, a destra, vicino al flat)
despi        = [41, 22, 4.0];

/* ---------------- Tasti ---------------- */
// tattili THT saldati su una basetta millefori
sw_main  = [12, 12, 4.3];   // 12x12x4.3
sw_sec   = [6, 6, 4.3];     // 6x6x4.3
main_d   = 10.5;            // cappuccio A/B
sec_cap  = [7.6, 4.4];      // cappuccio SU/MENU/GIU a pillola (X, Y)
sec_pitch= 11.0;
main_inset = 23.0;          // distanza centro A/B dalla parete interna
cap_clr  = 0.30;
cap_out  = 1.5;             // sporgenza dalla faccia
flange_t = 1.0;
flange_w = 1.0;
stem_pre = 0.2;             // precarico sullo switch
pcb_t    = 1.6;
solder_h = 1.5;
post     = 3.0;
icon_d   = 0.4;             // profondita' icone incise sui tasti

/* ---------------- Elettronica ---------------- */
bat       = [52, 35, 6.0];  // LiPo 503450 con margine per tolleranza/rigonfiamento
mcu       = [17.8, 21.0];   // Seeed XIAO ESP32-S3 Plus (X, Y), USB-C verso l'alto
mcu_pcb_t = 1.0;            // [VERIFICARE]
mcu_rail  = 1.5;            // binari sotto la XIAO (pad sul retro)
mcu_cx    = 70;             // centro X della XIAO
usb_c     = [9.0, 3.2];
usb_proj  = 1.0;            // sporgenza USB-C oltre il bordo scheda
usb_cut_clr = 0.6;
usb_plug  = [12.5, 7.0];    // incasso esterno per la spina
usb_plug_d= 0.8;
power_sw  = true;           // SS12D00G3 sulla parete alta
pwr_body  = [8.5, 3.5, 3.5];
pwr_slot  = [5.0, 2.2];     // asola levetta (X, Z)
pwr_x     = 30;

/* ---------------- Viti ---------------- */
// 4 viti M2 autofilettanti orizzontali (2 sotto, 2 sopra) che passano
// dalle pareti ed entrano nei blocchetti del coperchio.
scr_d_clear = 2.4;
scr_d_pilot = 1.7;
scr_head_d  = 4.2;
scr_head_h  = 0.8;
blk         = [8, 4.5];
blk_h       = 5.0;
scr_from_rim= 2.6;
lip_w = 1.2; lip_h = 1.5;

$fn = 48;
eps = 0.01;

/* =================== Grandezze derivate =================== */
pcb_h      = max(sw_main[1], sw_sec[1]) + 3;
pcb_y0     = 0.5;
btn_zone_h = pcb_y0 + pcb_h + 0.5;
disp_zone_h= panel[1] + 2*clr;
inner_w    = panel[0] + fpc_bend + 2*clr;
inner_h    = btn_zone_h + disp_zone_h;
W = inner_w + 2*wall;
H = inner_h + 2*wall;

sw_h_max  = max(sw_main[2], sw_sec[2]);
pcb_z     = face_t + flange_t + 1.0 + sw_h_max;      // faccia anteriore basetta
mcu_stack = mcu_rail + mcu_pcb_t + usb_c[1];
T1 = face_t + panel_t + panel_gap + max(bat[2], despi[2], mcu_stack) + 0.3 + lid_t;
T2 = pcb_z + pcb_t + solder_h + lid_t;
T  = ceil(max(T1, T2) * 2) / 2;
lid_in   = T - lid_t;
panel_z1 = face_t + panel_t;                         // retro del pannello
disp_y0  = btn_zone_h + clr;
disp_x0  = clr;

// basetta tasti e tasti
pcb_x0  = blk[0] + 4.5;
pcb_w   = inner_w - 2*pcb_x0;
btn_y   = pcb_y0 + pcb_h/2;
main_x  = [main_inset, inner_w - main_inset];          // [B, A] (vedi nota sulla X)
sec_x   = [for (i = [-1 : 1]) inner_w/2 + i*sec_pitch];
sec_icon= ["down", "menu", "up"];      // viste di fronte: SU, MENU, GIU da sinistra

// elettronica (sul coperchio)
bat_pos   = [0.5, disp_y0 + 4.0];
despi_pos = [inner_w - 0.5 - despi[0], disp_y0 + 4.0];
mcu_pos   = [mcu_cx - mcu[0]/2, inner_h - usb_proj - 0.2 - mcu[1]];
usb_x     = mcu_cx;
usb_z     = lid_in - mcu_rail - mcu_pcb_t - usb_c[1]/2;
top_blk_x = [blk[0]/2 + 3, disp_x0 + panel[0] - blk[0]/2 - 1];
bot_blk_x = [blk[0]/2 + 3, inner_w - blk[0]/2 - 3];
scr_z     = lid_in - scr_from_rim;
pwr_z     = lid_in - 3.6;
press_x   = [6, 26, 46, 66, 86];                      // pilastrini sul bordo basso del pannello

/* ---------------- controlli ---------------- */
stem_main = pcb_z - sw_main[2] - face_t - flange_t + stem_pre;
stem_sec  = pcb_z - sw_sec[2]  - face_t - flange_t + stem_pre;
assert(main_x[0] - main_d/2 - flange_w - cap_clr > pcb_x0 + post + 0.5, "Tasto A sopra i pilastrini");
assert(sec_x[0] - sec_cap[0]/2 > main_x[0] + main_d/2 + flange_w + 1, "Tasti secondari troppo vicini ad A");
assert(bat_pos[0] + bat[0] + 1 < despi_pos[0], "Batteria e DESPI si sovrappongono");
assert(bat_pos[1] + bat[1] + blk[1] + 0.5 <= inner_h, "Batteria sotto i blocchetti alti");
assert(despi_pos[1] + despi[1] + 2 < mcu_pos[1], "DESPI e XIAO si sovrappongono");
assert(mcu_pos[0] + mcu[0] + 1 < top_blk_x[1] - blk[0]/2, "XIAO sopra il blocchetto destro");
assert(bat_pos[1] + bat[1] + 0.5 < inner_h - pwr_body[1] - 1.2 - clr, "Interruttore sopra la batteria");
echo(str("INGOMBRO ESTERNO: ", W, " x ", H, " x ", T, " mm"));
echo(str("QUOTE BASETTA ", pcb_w, " x ", pcb_h, " mm; centri tasti dal bordo corto: A/B ",
          main_x[0] - pcb_x0, ", SU/MENU/GIU ", [for (x = sec_x) x - pcb_x0], ", dal bordo lungo ", btn_y - pcb_y0));
echo(str("T1(display) ", T1, "  T2(tasti) ", T2, "  stem main ", stem_main, "  stem sec ", stem_sec));

/* =================== Primitive =================== */
module rrect(size, r) {
    r2 = min(r, size[0]/2 - eps, size[1]/2 - eps);
    translate([r2, r2]) offset(r = r2) square([size[0] - 2*r2, size[1] - 2*r2]);
}
module rrect_c(size, r) translate([-size[0]/2, -size[1]/2]) rrect(size, r);
module stadium(size) {
    hull() for (s = [-1, 1]) translate([s*(size[0] - size[1])/2, 0]) circle(d = size[1]);
}
module outer_shape(h, ch = 0) {
    translate([-wall, -wall, 0]) hull() {
        translate([ch, ch, 0]) linear_extrude(eps) rrect([W - 2*ch, H - 2*ch], corner_r - ch);
        translate([0, 0, ch]) linear_extrude(h - ch) rrect([W, H], corner_r);
    }
}
module icon2d(kind, s = 3.0) {
    if (kind == "up")   polygon([[-s/2, -s*0.4], [s/2, -s*0.4], [0, s*0.45]]);
    if (kind == "down") polygon([[-s/2, s*0.4], [s/2, s*0.4], [0, -s*0.45]]);
    if (kind == "menu") for (i = [-1 : 1]) translate([0, i*0.9]) square([s, 0.5], center = true);
}

/* =================== Guscio frontale =================== */
module front() {
    difference() {
        union() {
            difference() {
                outer_shape(lid_in, edge_ch);
                translate([0, 0, face_t]) linear_extrude(T) rrect([inner_w, inner_h], corner_r - wall);
            }
            // battuta del bordo basso del pannello
            translate([disp_x0 + 4, disp_y0 - 1.2, face_t - eps]) cube([panel[0] - 8, 1.2, 2.0]);
            // battute del bordo destro (lasciano libero il centro per il flat)
            for (y = [disp_y0 + 1, disp_y0 + panel[1] - 9])
                translate([disp_x0 + panel[0] + clr, y, face_t - eps]) cube([1.2, 8, 2.0]);
            // pilastrini anteriori della basetta tasti
            for (x = [pcb_x0, pcb_x0 + pcb_w - post], y = [pcb_y0, pcb_y0 + pcb_h - post])
                translate([x, y, face_t - eps]) cube([post, post, pcb_z - face_t + eps]);
        }
        // finestra con svasatura a 45 gradi verso l'esterno
        wa = [active[0] + 2*win_margin, active[1] + 2*win_margin];
        wc = [disp_x0 + panel[0]/2 + active_off[0], disp_y0 + panel[1]/2 + active_off[1]];
        translate([wc[0], wc[1], 0]) hull() {
            translate([0, 0, face_t - 0.4]) linear_extrude(0.4 + eps) square(wa, center = true);
            translate([0, 0, -eps]) linear_extrude(eps)
                square([wa[0] + 2*(face_t - 0.4), wa[1] + 2*(face_t - 0.4)], center = true);
        }
        // fori tasti
        for (x = main_x) translate([x, btn_y, -1]) cylinder(d = main_d + 2*cap_clr, h = face_t + 2);
        for (x = sec_x) translate([x, btn_y, -1]) linear_extrude(face_t + 2)
            stadium([sec_cap[0] + 2*cap_clr, sec_cap[1] + 2*cap_clr]);
        // viti
        for (x = bot_blk_x) screw_hole(x, -wall, 1);
        for (x = top_blk_x) screw_hole(x, inner_h + wall, -1);
        // USB-C
        translate([usb_x, inner_h - 1, usb_z]) rotate([-90, 0, 0]) {
            linear_extrude(wall + 2) rrect_c([usb_c[0] + usb_cut_clr, usb_c[1] + usb_cut_clr], 1.2);
            translate([0, 0, 1 + wall - usb_plug_d]) linear_extrude(usb_plug_d + 1) rrect_c(usb_plug, 2);
        }
        // asola interruttore
        if (power_sw) translate([pwr_x, inner_h - 1, pwr_z]) rotate([-90, 0, 0])
            linear_extrude(wall + 2) rrect_c(pwr_slot, 0.6);
        // lettere incise all'esterno dei tasti principali (B a X piccola, A a X grande)
        for (i = [0 : 1]) translate([main_x[i] + (i == 0 ? -1 : 1) * (main_d/2 + 3.2), btn_y, -eps])
            mirror([1, 0, 0]) linear_extrude(0.4)
                text(i == 0 ? "B" : "A", size = 3.2, halign = "center", valign = "center",
                     font = "Liberation Sans:style=Bold");
    }
}
module screw_hole(x, y_out, dir) {
    translate([x, y_out, scr_z]) rotate([dir > 0 ? -90 : 90, 0, 0]) {
        translate([0, 0, -1]) cylinder(d = scr_d_clear, h = wall + 2);
        translate([0, 0, -1]) cylinder(d = scr_head_d, h = scr_head_h + 1);
    }
}

/* =================== Coperchio =================== */
module lid() {
    difference() {
        union() {
            translate([-wall, -wall, lid_in]) linear_extrude(lid_t) rrect([W, H], corner_r);
            // labbro di centraggio
            translate([0, 0, lid_in - lip_h]) linear_extrude(lip_h + eps) difference() {
                translate([clr, clr]) rrect([inner_w - 2*clr, inner_h - 2*clr], corner_r - wall - clr);
                translate([clr + lip_w, clr + lip_w])
                    rrect([inner_w - 2*clr - 2*lip_w, inner_h - 2*clr - 2*lip_w], max(0.5, corner_r - wall - clr - lip_w));
                // niente labbro sui fianchi dove ci sono batteria e DESPI
                translate([-1, bat_pos[1] - 1.5]) square([inner_w + 2, bat[1] + 3]);
            }
            // blocchetti vite in basso
            for (x = bot_blk_x) translate([x - blk[0]/2, clr, lid_in - blk_h]) cube([blk[0], blk[1], blk_h + eps]);
            // blocchetti vite in alto: scendono fino al pannello (0.5 mm per la schiuma)
            for (x = top_blk_x) translate([x - blk[0]/2, inner_h - clr - blk[1], panel_z1 + 0.5])
                cube([blk[0], blk[1], lid_in - panel_z1 - 0.5 + eps]);
            // pilastrini sul bordo basso del pannello
            for (x = press_x) translate([x - 1.5, disp_y0 + 0.4, panel_z1 + 0.5])
                cube([3, 3, lid_in - panel_z1 - 0.5 + eps]);
            // pilastrini che premono la basetta tasti
            for (x = [pcb_x0, pcb_x0 + pcb_w - post], y = [pcb_y0, pcb_y0 + pcb_h - post])
                translate([x, y, pcb_z + pcb_t + 0.1]) cube([post, post, lid_in - pcb_z - pcb_t - 0.1 + eps]);
            // culla batteria
            translate([0, 0, lid_in - 1.5]) linear_extrude(1.5 + eps) difference() {
                translate([bat_pos[0], bat_pos[1] - 1]) square([bat[0] + 1, bat[1] + 2]);
                translate([bat_pos[0], bat_pos[1]]) square([bat[0], bat[1]]);
                translate([bat_pos[0] + bat[0] - 1, bat_pos[1] + 8]) square([3, bat[1] - 16]);
            }
            // culla DESPI-C02
            translate([0, 0, lid_in - 1.2]) linear_extrude(1.2 + eps) difference() {
                translate([despi_pos[0] - 1, despi_pos[1] - 1]) square([despi[0] + 1.5, despi[1] + 2]);
                translate(despi_pos) square([despi[0], despi[1]]);
                translate([despi_pos[0] + 8, despi_pos[1] + despi[1] - 1]) square([despi[0] - 16, 3]);
                translate([despi_pos[0] - 2, despi_pos[1] + 5]) square([3, despi[1] - 10]);
            }
            // binari + spallette XIAO
            translate([0, 0, lid_in - mcu_rail]) linear_extrude(mcu_rail + eps)
                for (x = [mcu_pos[0] + 1, mcu_pos[0] + mcu[0] - 3]) translate([x, mcu_pos[1] + 2]) square([2, mcu[1] - 4]);
            translate([0, 0, lid_in - mcu_rail - mcu_pcb_t]) linear_extrude(mcu_rail + mcu_pcb_t + eps) difference() {
                translate([mcu_pos[0] - 1, mcu_pos[1] - 1]) square([mcu[0] + 2, mcu[1] + 1]);
                translate(mcu_pos) square([mcu[0], mcu[1] + 1]);
                translate([mcu_pos[0] + 3, mcu_pos[1] - 2]) square([mcu[0] - 6, 3]);
            }
            // supporto interruttore a slitta (corpo centrato sull'asola)
            if (power_sw) {
                zr = pwr_z - pwr_body[2]/2 - 0.8;
                translate([pwr_x - pwr_body[0]/2 - 1.2, inner_h - clr - pwr_body[1] - 1.2, zr])
                    difference() {
                        cube([pwr_body[0] + 2.4, pwr_body[1] + 1.2 - eps, lid_in - zr + eps]);
                        translate([1.2, 1.2, 0.8]) cube([pwr_body[0], pwr_body[1] + 1, pwr_body[2] + 0.2]);
                        translate([1.2 + 1, -1, 0.8]) cube([pwr_body[0] - 2, 3, pwr_body[2] + 0.2]); // piedini/fili
                    }
            }
        }
        // fori pilota viti
        for (x = bot_blk_x) translate([x, -1, scr_z]) rotate([-90, 0, 0]) cylinder(d = scr_d_pilot, h = blk[1] + 1.5);
        for (x = top_blk_x) translate([x, inner_h + 1, scr_z]) rotate([90, 0, 0]) cylinder(d = scr_d_pilot, h = blk[1] + 1.5);
        // incisione sul retro (si legge guardando il retro)
        translate([inner_w/2, inner_h/2, T - 0.4]) linear_extrude(1)
            text("ANKI", size = 8, halign = "center", valign = "center",
                                   font = "Liberation Sans:style=Bold");
    }
}

/* =================== Cappucci tasti =================== */
// costruiti con la faccia del dito a z = 0 (orientamento di stampa, senza supporti)
module btn_main() {
    hull() {
        cylinder(d = main_d - 1, h = eps);
        translate([0, 0, 0.5]) cylinder(d = main_d, h = cap_out + face_t - 0.5);
    }
    translate([0, 0, cap_out + face_t - eps]) cylinder(d = main_d + 2*cap_clr + 2*flange_w, h = flange_t);
    translate([0, 0, cap_out + face_t + flange_t - eps]) cylinder(d = 4, h = stem_main + eps);
}
module btn_sec(icon = "up") {
    difference() {
        union() {
            hull() {
                linear_extrude(eps) stadium([sec_cap[0] - 1, sec_cap[1] - 1]);
                translate([0, 0, 0.5]) linear_extrude(cap_out + face_t - 0.5) stadium(sec_cap);
            }
            translate([0, 0, cap_out + face_t - eps]) linear_extrude(flange_t)
                square([sec_cap[0], sec_cap[1] + 2*cap_clr + 2*flange_w + 0.8], center = true);
            translate([0, 0, cap_out + face_t + flange_t - eps]) cylinder(d = 3, h = stem_sec + eps);
        }
        translate([0, 0, -eps]) linear_extrude(icon_d) mirror([1, 0, 0]) icon2d(icon, 3.0);
    }
}

/* =================== Viste =================== */
module dummy_parts() {
    color("WhiteSmoke") translate([disp_x0, disp_y0, face_t]) cube([panel[0], panel[1], panel_t]);
    color("Gray") translate([disp_x0 + panel[0] - 1, disp_y0 + panel[1]/2 - 8, panel_z1]) cube([fpc_bend + 0.5, 16, 0.3]);
    color("DarkGreen") translate([pcb_x0, pcb_y0, pcb_z]) cube([pcb_w, pcb_h, pcb_t]);
    for (x = main_x) color("Black") translate([x - sw_main[0]/2, btn_y - sw_main[1]/2, pcb_z - sw_main[2]]) cube(sw_main);
    for (x = sec_x)  color("Black") translate([x - sw_sec[0]/2,  btn_y - sw_sec[1]/2,  pcb_z - sw_sec[2]])  cube(sw_sec);
    color("SteelBlue") translate([bat_pos[0], bat_pos[1], lid_in - bat[2]]) cube(bat);
    color("Teal") translate([despi_pos[0], despi_pos[1], lid_in - despi[2]]) cube(despi);
    color("Purple") translate([mcu_pos[0], mcu_pos[1], lid_in - mcu_rail - mcu_pcb_t]) cube([mcu[0], mcu[1], mcu_pcb_t]);
    color("Silver") translate([usb_x - usb_c[0]/2, inner_h - 7.3 + 0.0 - 0.2, usb_z - usb_c[1]/2]) cube([usb_c[0], 7.3, usb_c[1]]);
    if (power_sw) color("Orange") translate([pwr_x - pwr_body[0]/2, inner_h - clr - pwr_body[1], pwr_z - pwr_body[2]/2]) cube(pwr_body);
}
module caps_in_place() {
    for (x = main_x) color("Red") translate([x, btn_y, -cap_out]) btn_main();
    for (i = [0 : 2]) color("Red") translate([sec_x[i], btn_y, -cap_out]) btn_sec(sec_icon[i]);
}
module assembly(explode = 0) {
    color("#2b2b2b") front();
    caps_in_place();
    dummy_parts();
    color("#555", 0.95) translate([0, 0, explode]) lid();
}

if (part == "front")    front();
if (part == "lid")      translate([0, 0, T]) mirror([0, 0, 1]) lid();
if (part == "btn_main") btn_main();
if (part == "btn_up")   btn_sec("up");
if (part == "btn_menu") btn_sec("menu");
if (part == "btn_down") btn_sec("down");
if (part == "assembly") assembly(0);
if (part == "exploded") assembly(25);
if (part == "section")  difference() { assembly(0); translate([main_x[1], -50, -10]) cube([300, 300, 50]); }
if (part == "section_v")difference() { assembly(0); translate([usb_x, -50, -10]) cube([300, 300, 50]); }
if (part == "plate") {
    front();
    translate([W + 6, 0, 0]) translate([0, 0, T]) mirror([0, 0, 1]) lid();
    for (i = [0 : 1]) translate([i*16, -22, 0]) btn_main();
    for (i = [0 : 2]) translate([34 + i*12, -22, 0]) btn_sec(sec_icon[i]);
}
