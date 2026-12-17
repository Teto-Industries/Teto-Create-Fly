package com.zurrtum.create.content.contraptions;

/** Exercise a single frame without double-ticking every contraption in the GameTest level. */
public final class CollisionTestDriver {
    public static void collide(AbstractContraptionEntity entity) {
        ContraptionCollider.collideEntities(entity);
    }
}
