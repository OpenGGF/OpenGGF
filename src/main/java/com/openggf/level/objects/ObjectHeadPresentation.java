package com.openggf.level.objects;

import com.openggf.game.mutators.ObjectHeadRole;
import com.openggf.game.mutators.ObjectHeadScaleSource;
import com.openggf.game.session.WorldSessionPolicyAccess;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpritePresentation;
import com.openggf.level.render.SpritePresentationRenderer;

/** Render callback ownership is explicit; reusable ROM renderers never infer enemy types. */
final class ObjectHeadPresentation {
    private ObjectHeadPresentation() { }
    /** {@link #presentation} result for an object that draws exactly as the ROM does. */
    static final long NATIVE = -1L;

    static void draw(ObjectInstance owner, ObjectServices services, Runnable nativeDraw) {
        long presentation = presentation(owner, services);
        if (presentation == NATIVE) { nativeDraw.run(); return; }
        drawPresented(owner, services, presentation, nativeDraw);
    }

    /**
     * {@link #NATIVE} when {@code owner} has no head scale or body presentation,
     * so a caller can draw it directly without binding a draw callback; else the
     * scale percent (low 32 bits) and body flag (bit 32) for {@link #drawPresented}.
     */
    static long presentation(ObjectInstance owner, ObjectServices services) {
        if (services == null) return NATIVE;
        var source=WorldSessionPolicyAccess.getService(services.worldSession(),ObjectHeadScaleSource.class);
        int percent=100;
        if(source!=null&&owner.headPresentationRole()!=ObjectHeadRole.NONE) {
            var player=services.spriteManager()==null?null:services.spriteManager().getMainPlayable();
            percent=source.percent(owner.headPresentationRole(),player==null?0:player.getRingCount());
        }
        var metadata=owner.presentationMetadata();
        var role=role(metadata);
        var runtime=com.openggf.game.mutators.LivePresentationRuntime.from(services.worldSession());
        boolean body=runtime!=null&&runtime.tags(role);
        if(percent==100&&!body) return NATIVE;
        return (percent & 0xFFFFFFFFL) | (body ? 1L << 32 : 0L);
    }

    private static SpritePresentation.Role role(ObjectPresentationMetadata metadata) {
        return switch(metadata.role()) {
            case NONE -> SpritePresentation.Role.NONE;
            case BADNIK -> SpritePresentation.Role.BADNIK;
            case PICKUP -> SpritePresentation.Role.PICKUP;
        };
    }

    /** Draws through the presentation {@link #presentation} selected; never {@link #NATIVE}. */
    static void drawPresented(ObjectInstance owner, ObjectServices services, long presentation, Runnable nativeDraw) {
        int percent=(int) presentation;
        boolean body=(presentation & (1L << 32)) != 0;
        var metadata=owner.presentationMetadata();
        var role=role(metadata);
        GraphicsManager graphics=services.graphicsManager();
        var subject=new SpritePresentation.Subject(owner.getName()+":"+ObjectRenderParts.slotIndex(owner),
                SpritePresentation.Part.OBJECT_BODY,false,percent,null,
                body?new SpritePresentation.Body(role,metadata.anchorX(),metadata.anchorY()):null);
        Runnable draw=()->SpritePresentation.withSubject(graphics,subject,nativeDraw);
        if(SpritePresentation.isPreparing(graphics)||graphics.isSpriteSatCollectionActive()) draw.run();
        else SpritePresentationRenderer.draw(graphics,SpritePresentationRenderer.prepare(graphics,0,0,draw),0,0,layer->true);
    }
}
