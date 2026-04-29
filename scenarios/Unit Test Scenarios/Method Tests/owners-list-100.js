import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
    vus: 1,
    iterations: 100,
};

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
    const res = http.get(`${baseUrl}/owners`);

    check(res, {
        'owners list status is 200': (r) => r.status === 200,
    });

    sleep(1);
}
