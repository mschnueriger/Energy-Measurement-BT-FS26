import http from 'k6/http';
import { check, sleep } from 'k6';

// Note: the `iterations` value in the script-level `options` can be overridden
// by passing `--iterations` to the k6 CLI. The Gradle task will add
// `--iterations N` when you run `./gradlew runMeasuredScenario -Piterations=N`.
export const options = {
    vus: 1,
    iterations: 20, // see comment above
};

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
    const res = http.get(`${baseUrl}/owners/find`);

    check(res, {
        'status is 200': (r) => r.status === 200,
    });

    sleep(1);
}
