package com.k2erclone.app.shizuku;

interface ITouchService {
    void destroy() = 16777114;
    boolean injectTouchDown(int pointerId, float x, float y) = 1;
    boolean injectTouchMove(int pointerId, float x, float y) = 2;
    boolean injectTouchUp(int pointerId, float x, float y) = 3;
    void releaseAll() = 4;
}
