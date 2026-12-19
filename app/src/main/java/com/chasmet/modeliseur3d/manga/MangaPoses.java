package com.chasmet.modeliseur3d.manga;

/** Smooth periodic keyframes in the 45-parameter THA3 space. No camera movement. */
final class MangaPoses {
    static final int FPS = 12;

    private static double ease(double x) {
        double t = Math.min(1, Math.max(0, x));
        return t*t*(3-2*t);
    }

    private static float pulse(double seconds, double peak, double in, double out) {
        double delta = seconds - peak;
        return (float)ease(1 - Math.abs(delta)/(delta < 0 ? in : out));
    }

    static float[] at(int mode, int frame, int count) {
        float[] p = new float[45];
        double t = frame / (double)count, phase = t*2*Math.PI;
        float turn = (float)Math.sin(phase), lift = (float)(.5-.5*Math.cos(phase));
        float blink = pulse(frame, Math.round(count*.25), 1.65, 2.25);
        p[12] = p[13] = blink;
        p[44] = lift;
        p[39] = -.12f*lift;
        p[40] = .38f*turn;
        p[41] = .12f*turn;
        p[42] = .18f*turn;
        p[43] = -.06f*turn;
        p[37] = .19f*turn;
        switch (mode) {
            case 1: // Smile
                p[8] = p[9] = .7f*lift;
                p[14] = p[15] = .42f*lift*(1-blink);
                p[34] = p[35] = .9f*lift;
                p[26] = .43f*lift;
                p[41] = -.43f*lift;
                break;
            case 2: // Surprise
                float shock = pulse(t, .47, .24, .47);
                p[6] = p[7] = shock;
                p[16] = p[17] = .72f*shock*(1-blink);
                p[24] = p[25] = .46f*shock;
                p[30] = .72f*shock;
                p[39] = -.31f*shock;
                p[40] *= .44f;
                break;
            case 3: // Defiant shout
                float attack = pulse(t,.55,.24,.42);
                p[2] = p[3] = .95f*lift;
                p[26] = .95f*attack;
                p[39] = .2f*lift - .46f*attack;
                p[40] = -.42f*turn;
                p[42] = -.34f*turn;
                break;
            case 4: // A short, silent line with independent vowel shapes
                double beat = frame / (double)FPS;
                int[] vowels = {26,27,30,28,29,26,30,27,26,28,30,27,29,26,28,30};
                for (int i=0; i<vowels.length; i++) {
                    double when = .17 + i*.247;
                    if (when < count/(double)FPS-.10) {
                        p[vowels[i]] += (.63f+(i%3)*.14f)*pulse(beat,when,.14,.16);
                    }
                }
                p[6] = p[7] = .4f*lift;
                p[39] += .065f*(float)Math.sin(phase*3);
                break;
            default:
                p[37] = .43f*(float)Math.tanh(turn*1.7);
                p[40] = .76f*turn;
                p[42] = .34f*turn;
        }
        return p;
    }

    private MangaPoses() {}
}
