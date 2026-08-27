package com.johnson.habit.dto;


import com.johnson.habit.entity.enums.Gender;
import lombok.Data;

@Data
public class UserDTO {
    private String username;
    private String firstName;
    private String lastName;
    private String password;
    private String email;
    private String  dateOfBirth;
    private Gender gender;
    private String avatarUrl;

}
