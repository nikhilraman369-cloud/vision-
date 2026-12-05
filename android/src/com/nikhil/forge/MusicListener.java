package com.nikhil.forge;

import android.service.notification.NotificationListenerService;

/** Empty listener: Android only lets an app read and control other apps' music (YouTube Music, Spotify)
 *  when the user has granted it "notification access". Nothing is read from notifications. */
public class MusicListener extends NotificationListenerService { }
