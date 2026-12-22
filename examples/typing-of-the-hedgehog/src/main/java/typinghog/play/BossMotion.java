package typinghog.play;

/** ROM motion vocabulary for the puppets. Typing holds at telegraphs/windows, never native AI. */
final class BossMotion {
    enum Kind { GREEN_HILL, FINAL_ZONE, DEATH_EGG, EMERALD_HILL, SHIP }
    enum Attack { BALL, CYLINDERS, PLASMA, WALK, SENSOR_SLAM, BOMBS, PUNCH, DRILL }

    final Kind kind;
    Attack attack;
    int cycle;
    int x;
    int y;
    int homeX;
    int homeY;
    int side;
    int tick;
    int ballAngle = 0x4080;
    int ballSpeed = -0x200;
    boolean ballReverse;
    int cylinderTravel;
    int occupied;
    int partner;
    int punchX;
    int punchY;
    int sensorX;
    int sensorY;
    int flightY;
    int velocityY;
    int walkX;
    int walkY;
    int bombLandRow;
    int chargeEndX;
    boolean impact;

    int camX;
    int camY;
    int camW = 400;

    BossMotion(Kind kind) { this.kind = kind; }

    void syncCamera(Course course) {
        var camera = course.camera();
        camX = camera.getX();
        camY = camera.getY();
        camW = camera.getWidth();
    }

    /** Stock S1 Final Zone camera X (DLE_FZ_Arena, _inc/DynamicLevelEvents.asm:789-796). */
    static final int STOCK_FZ_CAM_X = 0x2450;

    void anchor(Course course, int side, BossRig rig) {
        syncCamera(course);
        anchor(camX, camY, camW, course.anchorX(), course.anchorY(), side, rig);
    }

    void anchor(int camX, int camY, int camW, int anchorX, int anchorY, int side, BossRig rig) {
        this.camX = camX;
        this.camY = camY;
        this.camW = camW;
        this.side = side;
        if (kind == Kind.FINAL_ZONE) {
            homeX = camX + camW / 2;
        } else {
            // Keep each rig's rear extent clear of the viewport wall and give a balanced gap from Sonic
            // at both 320px and 400px widths. Extents follow the ROM mappings:
            //   DEATH_EGG: ObjC7_MapUnc_3E5F8 (s2.asm:84612), body -$2C..+$44 and jet +$38 (68px rear)
            //   EMERALD_HILL: Obj56_MapUnc_2FA58 (s2.asm:64203) rear +$30 (48px), loc_2F098 (s2.asm:63444-63496) drill -$36 (-70px tip)
            int backMargin = switch (kind) {
                case DEATH_EGG -> 84;
                case EMERALD_HILL, SHIP -> 68;
                default -> 64;
            };
            int frontMargin = kind == Kind.EMERALD_HILL ? 84 : kind == Kind.DEATH_EGG ? 60 : 64;
            int idealGap = switch (kind) {
                case DEATH_EGG -> Math.min(camW * 2 / 5, 168);
                case EMERALD_HILL -> Math.min(camW / 2, 196);
                case GREEN_HILL -> Math.min(camW * 3 / 8, 136);
                default -> Math.min(camW * 3 / 8, 148);
            };
            int minX = camX + (side > 0 ? frontMargin : backMargin);
            int maxX = camX + camW - (side > 0 ? backMargin : frontMargin);
            int wanted = anchorX + side * idealGap;
            homeX = minX <= maxX ? Math.max(minX, Math.min(maxX, wanted)) : camX + camW / 2;
        }
        int rigHeight = rig != null ? rig.height() : 72;
        boolean grounded = rig != null && rig.grounded();
        homeY = switch (kind) {
            // BGHZ_ShipStart (_incObj/3D, 48 Boss - GHZ Main and Wrecking Ball.asm:90-98) hovers at
            // boss_ghz_y+$38; GBall_AnchorPos=32 and GBall_PosData radius=$60 put the ball near Sonic.
            case GREEN_HILL -> Math.max(camY + 52, Math.min(camY + 80, anchorY - 128));
            // ObjC7_ChildDeltas (s2.asm:84212-84220): head -$34, lower leg +$3C; ObjC7_MapUnc_3E5F8
            // (s2.asm:84612) foot sole extends +$20 below leg (+92 total vs Sonic's +19 -> anchorY-73).
            case DEATH_EGG -> Math.max(camY + 64, anchorY - 73);
            // Obj56_MapUnc_2FA58 (s2.asm:64203): wheels +20 with 16px half-height (+36 vs Sonic +19).
            case EMERALD_HILL -> anchorY - 17;
            case FINAL_ZONE -> camY + 112;
            case SHIP -> grounded
                    ? Math.max(camY + 56, anchorY - rigHeight)
                    : Math.max(camY + 52, Math.min(camY + 148, anchorY - rigHeight));
        };
        x = homeX;
        y = homeY;
    }

    boolean inStockFzArena() { return kind == Kind.FINAL_ZONE && Math.abs(camX - STOCK_FZ_CAM_X) <= 128; }

    void begin(Course course) {
        syncCamera(course);
        begin(camX, camY, camW, course.anchorX(), course.anchorY(), course.random());
    }

    void begin(int camX, int camY, int camW, int anchorX, int anchorY, java.util.SplittableRandom random) {
        this.camX = camX;
        this.camY = camY;
        this.camW = camW;
        tick = 0;
        impact = false;
        bombLandRow = 0;
        cylinderTravel = 0;
        flightY = 0;
        velocityY = 0;
        attack = switch (kind) {
            case GREEN_HILL, SHIP -> Attack.BALL;
            case FINAL_ZONE -> (cycle & 1) == 0 ? Attack.CYLINDERS : Attack.PLASMA;
            // loc_3D640/byte_3D680 (s2.asm:82804-82828) increments first, then selects 0,2,4,2
            // (walk, jump, punch, jump). loc_3D7F0 creates bombs after a landing when facing the player.
            case DEATH_EGG -> switch (cycle % 6) {
                case 0 -> Attack.WALK;
                case 1, 4 -> Attack.SENSOR_SLAM;
                case 2, 5 -> Attack.BOMBS;
                default -> Attack.PUNCH;
            };
            case EMERALD_HILL -> Attack.DRILL;
        };
        if (attack == Attack.CYLINDERS) {
            // BossFinal_CylinderPairs: 0,1; 1,2; 2,3; 3,0; either member can hold Eggman.
            int first = random.nextInt(4);
            boolean swap = random.nextBoolean();
            occupied = swap ? (first + 1) % 4 : first;
            partner = swap ? first : (first + 1) % 4;
        }
        if (attack == Attack.BALL && kind == Kind.GREEN_HILL) {
            // BGHZ_ChgDir: $100 (1px/frame), with the $40-row crossing from BGHZ_ShipMove.
            x = Math.max(camX + 64,
                    Math.min(camX + camW - 64,
                            anchorX + ((cycle & 1) == 0 ? side * 64 : 0)));
            // Keep GBall_Move's accumulator between attacks: alternate half-swings form
            // the native 256-row period. Only the typing hold pauses it.
        } else {
            x = homeX;
        }
        walkX = x << 8;
        walkY = homeY << 8;
        y = homeY;
        sensorX = anchorX;
        sensorY = anchorY;
        punchX = x - 12 * side;
        punchY = y + 8;
        // loc_2F484 (s2.asm:63732-63745) reverses the drill car at arena bounds. On the typing stage
        // the car charges across the open runway and stops with clean daylight ahead of its -$36
        // loc_2F098 (s2.asm:63444-63496) drill tip (70px total front extent) so OPEN/talk-back never
        // crowds Sonic's face at either 320px or 400px width.
        int gap = Math.abs(homeX - anchorX);
        int stop = Math.min(116, Math.max(88, gap - 48));
        chargeEndX = anchorX + side * stop;
    }

    /** Advance just the ROM motion, after the player has had time to type. */
    boolean advance(Course course) {
        syncCamera(course);
        return advance(camX, camY, camW, course.anchorX(), course.anchorY());
    }

    boolean advance(int camX, int camY, int camW, int anchorX, int anchorY) {
        this.camX = camX;
        this.camY = camY;
        this.camW = camW;
        tick++;
        switch (attack) {
            case BALL -> {
                if (kind == Kind.GREEN_HILL) {
                    // BGHZ_ShipMove/ChgDir: wait $40 rows, then a $40-row crossing at $100.
                    // Alternate the 64px passes so the craft stays over the standing arena.
                    if (tick > 64) x += (cycle % 2 == 0 ? -side : side);
                    // BGHZ_ShipUpdate: CalcSine >> 6, counter +=2 (4px bob, 128-row period).
                    y = homeY + (int) Math.round(Math.sin(tick * Math.PI / 64) * 4);
                    swing();
                    if (Math.abs(ballX() - anchorX) < 28
                            && Math.abs(ballY() - anchorY) < 40) impact = true;
                } else {
                    // Non-specialized zone bosses/minibosses (SHIP): hold their side and lunge
                    // toward Sonic without overlapping his stand spot.
                    int lunge = Math.max(0, Math.min(48, Math.abs(homeX - anchorX) - 72));
                    int dx = tick <= 64 ? 0 : tick <= 96 ? (tick - 64) * lunge / 32 : (128 - tick) * lunge / 32;
                    x = homeX - side * dx;
                    y = homeY + (int) Math.round(Math.sin(tick * Math.PI / 64) * 4);
                    if (tick == 96) impact = true;
                }
                return tick >= 128;
            }
            case CYLINDERS -> {
                // EggmanCylinder_Top/Bottom: .5px until $10, then 3px, total travel $A0.
                cylinderTravel = Math.min(160 << 8,
                        cylinderTravel + (cylinderTravel > 16 << 8 ? 0x300 : 0x80));
                x = pillarX(occupied);
                y = pillarY(occupied) + (occupied < 2 ? -10 : 14);
                if (cylinderTravel >= 160 << 8) { impact = true; return true; }
            }
            case PLASMA -> {
                // BossPlasma_Drop/Move: $140 vertical speed (1.25px/frame).
                flightY += 0x140;
                if (plasmaY() >= anchorY) { impact = true; return true; }
            }
            case WALK -> {
                // One stride from off_3E40C -> byte_3E450/468/480/494.
                // Headers $20,$10,$10,$10; body deltas (0,-4),(-16,-4),(-8,4),(0,8)
                // are signed sixteenths per row (loc_3E1AA shifts by 4 into 8.8 velocity).
                int dx = tick <= 32 ? 0 : tick <= 48 ? -16 : tick <= 64 ? -8 : 0;
                int dy = tick <= 48 ? -4 : tick <= 64 ? 4 : 8;
                walkX += dx * 16 * side;
                walkY += dy * 16;
                x = walkX >> 8;
                y = walkY >> 8;
                if (tick == 80) impact = true;
                return tick >= 80;
            }
            case PUNCH -> {
                // loc_3DACC: arm drops for $10 rows at +$20 gravity; loc_3DB32 flies
                // for $20 rows at $800 X speed, then returns for another $20.
                if (tick <= 16) {
                    velocityY += 0x20;
                    flightY += velocityY;
                    punchY = homeY + 8 + (flightY >> 8);
                } else if (tick <= 48) {
                    punchX -= 8 * side;
                    if (!impact && (punchX - anchorX) * side <= 0) impact = true;
                } else {
                    punchX += 8 * side;
                    punchY += Integer.signum(homeY + 8 - punchY);
                }
                if (tick == 48) impact = true;
                return tick >= 80;
            }
            case SENSOR_SLAM -> {
                // loc_3D720/744 rises $100px at -$200 for $80 rows; loc_3D784/7B8
                // relocates to the sensor lock then drops at $800 for $20 rows.
                if (tick <= 128) y = homeY - tick * 2;
                else {
                    // The sensor/hazard locks onto Sonic, while the body lands on its own
                    // side of the typing stage. Keep loc_3D784/7B8's rise/drop velocities.
                    x = homeX;
                    y = homeY - 256 + (tick - 128) * 8;
                }
                if (tick >= 160) { impact = true; return true; }
            }
            case BOMBS -> {
                // ObjC7_EggmanBomb loc_3DF04 -> ObjectMoveAndFall (+$38 gravity),
                // then loc_3DF36 waits $40 before exploding. Land at the controlled stand's floor.
                if (bombLandRow == 0) {
                    velocityY += 0x38;
                    flightY += velocityY;
                    if (homeY - 20 + (flightY >> 8) >= sensorY) bombLandRow = tick;
                }
                if (bombLandRow > 0 && tick - bombLandRow >= 64) { impact = true; return true; }
            }
            case DRILL -> {
                // Obj56_VehicleMain_Sub2_2 / Sub4 (s2.asm:63591-63603): x_vel=-$200, reversing at arena edge.
                x -= side * 2;
                if (!impact && (x - chargeEndX) * side <= 12) impact = true;
                return (x - chargeEndX) * side <= 0;
            }
        }
        return false;
    }

    int bombRows() {
        int falling = 0, speed = 0, rows = 0;
        while (homeY - 20 + (falling >> 8) < sensorY) {
            speed += 0x38;
            falling += speed;
            rows++;
        }
        return rows + 64;
    }

    int chargeRows() { return Math.max(1, (Math.abs(homeX - chargeEndX) + 1) / 2); }

    int plasmaX(int copy) {
        int start = inStockFzArena()
                ? STOCK_FZ_CAM_X + 0x128 - copy * 0x4F
                : camX + camW * (copy + 1) / 5;
        // BossPlasma_Drop sets obVelX to the pixel difference (an 8.8 velocity), not *$100.
        return start + (sensorX - start) * tick / 256;
    }

    private void swing() {
        // GBall_Move uses fixed-point angle and +/-8 acceleration, switches at +/-$200.
        // This produces a 256-row period; there is no invented sine amplitude/period.
        ballSpeed += ballReverse ? -8 : 8;
        ballAngle = (ballAngle + ballSpeed) & 0xffff;
        if (ballSpeed == 0x200) ballReverse = true;
        if (ballSpeed == -0x200) ballReverse = false;
    }

    double ballRadians() { return (ballAngle >> 8) * Math.PI / 128; }
    int ballX() { return x + (int) Math.round(Math.cos(ballRadians()) * 96) * side; }
    int ballY() { return y + 32 + (int) Math.round(Math.sin(ballRadians()) * 96); }
    int plasmaY() { return camY + 72 + (flightY >> 8); }
    int launcherX() { return inStockFzArena() ? STOCK_FZ_CAM_X + 0x138 : camX + camW / 2; }
    int launcherY() { return inStockFzArena() ? camY + 0x2C : camY + 40; }
    int panelX() { return inStockFzArena() ? Math.min(camX + camW - 24, STOCK_FZ_CAM_X + 0x160) : camX + camW - 32; }
    int panelY() { return camY + 128; }
    int pillarX(int i) {
        // EggmanCylinder_PosData (_incObj/85,84,86 Boss - FZ Main, Cylinders, and Plasma Balls.asm:754-758):
        // floor at boss_fz_x+$80/$100, ceiling at boss_fz_x+$40/$C0. Use exact ROM bay coordinates in
        // the stock FZ chamber; scale by viewport width elsewhere (e.g. Boss Rush).
        if (inStockFzArena()) {
            return STOCK_FZ_CAM_X + switch (i) { case 0 -> 0x80; case 1 -> 0x100; case 2 -> 0x40; default -> 0xC0; };
        }
        int lane = switch (i) { case 0 -> 2; case 1 -> 4; case 2 -> 1; default -> 3; };
        return camX + camW * lane / 5;
    }
    int pillarY(int i) {
        int travel = cylinderTravel >> 8;
        return camY + (i < 2 ? 272 - travel : -80 + travel);
    }
    int pillarFrame(int i) {
        int travel = cylinderTravel >> 8;
        int start = i < 2 ? 8 : 39;
        return travel < start ? 0 : Math.min(10, 1 + (travel - start) / 16);
    }
}
