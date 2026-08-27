package com.johnson.habit.service.serviceImpl;

import com.johnson.habit.service.CheckInService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CheckInServiceImpl implements CheckInService {

    @Override
    public int checkInsToday(String token) {

        return 0;
    }
}
