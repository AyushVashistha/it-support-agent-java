package com.acme.itsupport.web;

import com.sun.net.httpserver.HttpServer;

/** A group of HTTP routes that can be plugged into {@link ChatServer} without changing it. */
@FunctionalInterface
public interface WebModule {

    void register(HttpServer server);
}
