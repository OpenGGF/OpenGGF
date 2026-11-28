package com.openggf.game.internal;

import com.openggf.game.GameServices;
import com.openggf.game.GameStateManager;
import com.openggf.game.NativeGameStateOps;

/** Native Mega Drive score-life branches in displayed points. */
public enum RetailScoreAdditionPolicy implements ScoreAdditionPolicy {
    SCORE_LIVES(true, true),
    SCORE_LIVES_RETAINED_ON_CONTINUE(true, false),
    THRESHOLD_ONLY(false, false);

    private final boolean awardsLife;
    private final boolean resetsOnContinue;

    RetailScoreAdditionPolicy(boolean awardsLife, boolean resetsOnContinue) {
        this.awardsLife = awardsLife;
        this.resetsOnContinue = resetsOnContinue;
    }

    @Override
    public int maximumScore() {
        return RETAIL_MAXIMUM;
    }

    @Override
    public void scoreAdded(GameStateManager state, int score) {
        if (NativeGameStateOps.advanceScoreLifeThreshold(state, score) && awardsLife) {
            NativeGameStateOps.awardByteLife(state);
            var audio = GameServices.audio();
            var profile = audio.getAudioProfile();
            if (profile != null) audio.playMusic(profile.getExtraLifeMusicId());
        }
    }

    @Override
    public boolean resetsLifeThresholdOnContinue() {
        return resetsOnContinue;
    }
}
