package com.openggf.net.hub;
import com.openggf.net.protocol.GhostPackets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class TestRelevanceClassifierWrap {
    @Test
    void viewportSpansBothWrapSeamsWithoutARecipientPose() {
        var classifier = new RelevanceClassifier();
        classifier.geometry(new TrackValidationProfile(4096, 2048, 32, 60, 4096, 2048, 5, 12));
        classifier.updatePosition(1, 4092, 2044);
        classifier.updatePosition(2, 600, 50);
        classifier.rebucket();
        assertArrayEquals(new int[] {1},
                classifier.nearSlotsFor(0, new GhostPackets.Viewport(3880, 1970, 528, 224)));
    }

 @Test void seamIsNearHorizontallyAndVertically() {
  var c=new RelevanceClassifier(); c.geometry(new TrackValidationProfile(4096,2048,32,60,4096,2048,5,12));
  c.updatePosition(0,4,4); c.updatePosition(1,4092,2044); c.updatePosition(2,2000,1000); c.rebucket();
  assertEquals(java.util.Set.of(1),c.nearSetFor(0));
 }
}
