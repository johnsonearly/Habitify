package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.*;

/** The key pair this server signs browser messages with, when none is configured. There is only ever one row. */
@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "push_keys")
public class PushKeys {
    public static final int ONLY_ID = 1;

    @Id
    private Integer id;

    @Column(nullable = false, length = 100)
    private String publicKey;

    @Column(nullable = false, length = 100)
    @ToString.Exclude
    private String privateKey;
}
