package dev.bhavyam.min.music

import dev.bhavyam.min.music.LikeAction.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

class LikeActionTest {
    @Test fun `likes, however a player names them`() {
        assertEquals(Kind.Like, LikeAction.kindOf("ADD_TO_COLLECTION", "Add to Liked Songs"))
        assertEquals(Kind.Like, LikeAction.kindOf("com.app.THUMBS_UP", ""))
        assertEquals(Kind.Like, LikeAction.kindOf("toggle", "Favourite"))
    }

    @Test fun `a like that is already there is taken back`() {
        assertEquals(Kind.Unlike, LikeAction.kindOf("REMOVE_FROM_COLLECTION", "Remove from Liked Songs"))
        assertEquals(Kind.Unlike, LikeAction.kindOf("x", "Unlike"))
    }

    @Test fun `never a dislike or another button`() {
        assertEquals(Kind.Other, LikeAction.kindOf("THUMBS_DOWN", "Dislike"))
        assertEquals(Kind.Other, LikeAction.kindOf("TOGGLE_SHUFFLE", "Shuffle"))
        assertEquals(Kind.Other, LikeAction.kindOf("START_RADIO", "Go to radio"))
    }
}
