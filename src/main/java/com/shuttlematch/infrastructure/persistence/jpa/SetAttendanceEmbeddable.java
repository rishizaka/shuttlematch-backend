package com.shuttlematch.infrastructure.persistence.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * set_attendances テーブルの1行(あるセットを開始した時点で在席していた1人)。
 */
@Embeddable
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class SetAttendanceEmbeddable {

    @Column(name = "set_number", nullable = false)
    private int setNumber;

    @Column(name = "participant_id", nullable = false)
    private UUID participantId;
}
