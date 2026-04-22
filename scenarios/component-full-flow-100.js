import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
    vus: 1,
    iterations: 100,
};

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
    const responses = [
        http.get(`${baseUrl}/`),
        http.get(`${baseUrl}/owners/find`),
        http.get(`${baseUrl}/owners`),
        http.get(`${baseUrl}/owners/1`),
        http.get(`${baseUrl}/owners/1/edit`),
        http.get(`${baseUrl}/owners/1/pets/new`),
        http.get(`${baseUrl}/owners/1/pets/1/edit`),
        http.get(`${baseUrl}/owners/1/pets/1/visits/new`),
        http.get(`${baseUrl}/vets`),
        http.get(`${baseUrl}/vets.html`),
    ];

    check(responses, {
        'all full-flow responses are 200': (items) => items.every((r) => r.status === 200),
    });

    sleep(1);
}

