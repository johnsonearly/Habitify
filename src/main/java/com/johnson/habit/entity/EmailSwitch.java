package com.johnson.habit.entity;

import com.johnson.habit.entity.enums.EmailKind;
import jakarta.persistence.*;
import lombok.Data;

/** An automatic email an admin switched on or off for everyone. Without a row it's on. */
@Entity
@Data
@Table(name = "email_switch")
public class EmailSwitch {
    @Id
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private EmailKind kind;
    private boolean enabled;
}
