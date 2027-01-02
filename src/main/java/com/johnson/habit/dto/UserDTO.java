package com.johnson.habit.dto;


import com.johnson.habit.entity.enums.Gender;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class UserDTO {
    @NotBlank
    private String username;
    private String firstName;
    private String lastName;
    @NotBlank
    private String password;
    private String email;
    private String  dateOfBirth;
    private Gender gender;
    private String avatarUrl;
    /** They ticked the box for emails about achievements and their squad, which starts out empty. Left out means no. */
    private boolean emailUpdates;

}
