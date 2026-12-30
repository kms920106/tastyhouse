package com.tastyhouse.application.banner.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.banner.model.Banner;
import com.tastyhouse.domain.banner.vo.BannerId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface BannerLoadPort {

    Optional<Banner> findActiveById(BannerId id);

    default Banner loadActiveById(BannerId id) {
        return findActiveById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.BANNER_NOT_FOUND));
    }
}
