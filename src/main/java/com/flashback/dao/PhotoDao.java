package com.flashback.dao;

import com.flashback.model.Photo;

import java.util.List;

public interface PhotoDao extends CrudDao<Long, Photo> {
    List<Photo> findByEventId(long eventId);
}