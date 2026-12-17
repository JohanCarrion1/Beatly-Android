package com.beatly.app.core.domain.source

import com.beatly.app.core.domain.model.Track

typealias YouTubeVideoResolver = suspend (String, suspend (Track) -> Boolean) -> Track?
