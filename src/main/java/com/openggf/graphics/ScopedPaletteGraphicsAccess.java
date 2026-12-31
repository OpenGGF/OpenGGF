package com.openggf.graphics;

/** Engine-only, exact-owner palette handles. The numeric bank is derived GPU state and is never captured as gameplay state. */
public final class ScopedPaletteGraphicsAccess {
    private ScopedPaletteGraphicsAccess() { }
    private static void engineCaller() {
        var caller=com.openggf.util.EngineCallerAccess.callerOutside(ScopedPaletteGraphicsAccess.class);
        if(caller.getClassLoader()!=ScopedPaletteGraphicsAccess.class.getClassLoader())
            throw new SecurityException("Scoped palette admission belongs to the engine renderer");
    }
    public static final class Bank {
        private final GraphicsManager graphics;private final Object owner;private final int base;private final long generation;
        private final PaletteTextureOwner residency;
        private volatile boolean released;
        private Bank(GraphicsManager graphics,Object owner,int base) {
            this.graphics=graphics;this.owner=owner;this.base=base;
            residency=graphics.paletteTextures();
            generation=residency.scopedPaletteGeneration(owner);
        }
    }
    public static Bank acquire(GraphicsManager graphics,Object owner,PaletteView[] palettes) {
        engineCaller();return new Bank(graphics,owner,graphics.paletteTextures().scopedPaletteBank(owner,palettes));
    }
    public static boolean valid(Bank bank,GraphicsManager graphics,Object owner) {
        engineCaller();
        return validBank(bank, graphics, owner);
    }
    private static boolean validBank(Bank bank, GraphicsManager graphics, Object owner) {
        return bank!=null&&!bank.released&&bank.graphics==graphics&&bank.owner==owner
                &&!bank.residency.deferChange()
                &&bank.residency.scopedPaletteBankValid(owner,bank.base,bank.generation);
    }
    public static int base(Bank bank,GraphicsManager graphics,Object owner) {
        engineCaller();
        return checkedBase(bank, graphics, owner);
    }
    private static int checkedBase(Bank bank, GraphicsManager graphics, Object owner) {
        if (!validBank(bank, graphics, owner))
            throw new IllegalArgumentException("Palette bank belongs to another owner, generation or render host");
        return bank.base;
    }
    public static boolean rowsResident(Bank bank, GraphicsManager graphics, Object owner, int texture) {
        return valid(bank, graphics, owner) && graphics.paletteTextures().scopedPaletteRowsResident(texture, bank.base);
    }
    /** Admit a fixed engine pass once. Each read still checks its live owner and generation. */
    public static Reader reader(GraphicsManager graphics, Object owner) {
        engineCaller();
        return new Reader(graphics, owner);
    }
    public static final class Reader {
        private final GraphicsManager graphics;
        private final Object owner;

        private Reader(GraphicsManager graphics, Object owner) {
            this.graphics = java.util.Objects.requireNonNull(graphics);
            this.owner = java.util.Objects.requireNonNull(owner);
        }

        public int base(Bank bank) {
            return checkedBase(bank, graphics, owner);
        }

        public boolean rowsResident(Bank bank, int texture) {
            return validBank(bank, graphics, owner)
                    && graphics.paletteTextures().scopedPaletteRowsResident(texture, bank.base);
        }
    }
    public static void release(Bank bank,Object owner) {
        engineCaller();if(bank==null)return;
        if(bank.owner!=owner)throw new IllegalArgumentException("Palette bank belongs to another owner");
        if(!bank.released) {
            bank.residency.releaseScopedPaletteBank(owner,bank.generation);
            bank.released=true;
        }
    }
    public static void bindWorld(GraphicsManager graphics,Object world) {
        engineCaller();graphics.paletteTextures().bindScopedPaletteWorld(world);
    }
    public static void leaveAssembly(GraphicsManager graphics,Object world) {
        engineCaller();if(graphics!=null)graphics.paletteTextures().clearScopedUnderwaterBasis(world);
    }
}
