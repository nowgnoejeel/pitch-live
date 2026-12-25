package com.pitchlive.eventaggregator.players;

import java.util.Optional;

/** 화면에 보이는 포지션 묶음. */
public enum PositionGroup {
    GK, CB, LB, RB, LWB, RWB, DM, CM, AM, LM, RM, LW, RW, ST;

    /** Live API의 자리 이름이 속한 묶음. 모르는 이름이면 비어 있다. */
    static Optional<PositionGroup> of(String livePosition) {
        return Optional.ofNullable(switch (livePosition) {
            case "goalkeeper" -> GK;
            case "center-back", "left-center-back", "right-center-back" -> CB;
            case "left-back" -> LB;
            case "right-back" -> RB;
            case "left-wing-back" -> LWB;
            case "right-wing-back" -> RWB;
            case "center-defensive-midfield", "left-defensive-midfield", "right-defensive-midfield" -> DM;
            case "center-midfield", "left-center-midfield", "right-center-midfield" -> CM;
            case "center-attacking-midfield", "left-attacking-midfield", "right-attacking-midfield" -> AM;
            case "left-midfield" -> LM;
            case "right-midfield" -> RM;
            case "left-wing" -> LW;
            case "right-wing" -> RW;
            case "center-forward", "left-center-forward", "right-center-forward", "secondary-striker" -> ST;
            case null, default -> null;
        });
    }
}
