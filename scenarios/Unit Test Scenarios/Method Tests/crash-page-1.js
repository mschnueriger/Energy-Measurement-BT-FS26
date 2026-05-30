import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
    vus: 1,
    iterations: 20,
};

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
    const res = http.get(`${baseUrl}/oups`);

    // This endpoint intentionally throws an exception, so we expect a 500 error
    check(res, {
        'crash page returns error status': (r) => r.status === 500,
    });

    sleep(1);
}
